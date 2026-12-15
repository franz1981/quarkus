package io.quarkus.resteasy.reactive.jackson.deployment.processor;

import static org.jboss.jandex.gizmo2.Jandex2Gizmo.classDescOf;
import static org.jboss.jandex.gizmo2.Jandex2Gizmo.constructorDescOf;
import static org.jboss.jandex.gizmo2.Jandex2Gizmo.fieldDescOf;
import static org.jboss.jandex.gizmo2.Jandex2Gizmo.methodDescOf;

import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import org.jboss.jandex.ClassInfo;
import org.jboss.jandex.DotName;
import org.jboss.jandex.FieldInfo;
import org.jboss.jandex.IndexView;
import org.jboss.jandex.MethodInfo;
import org.jboss.jandex.PrimitiveType;
import org.jboss.jandex.Type;
import org.jboss.logging.Logger;

import io.quarkus.gizmo2.ClassOutput;
import io.quarkus.gizmo2.Const;
import io.quarkus.gizmo2.Expr;
import io.quarkus.gizmo2.Gizmo;
import io.quarkus.gizmo2.creator.BlockCreator;
import io.quarkus.gizmo2.creator.BodyCreator;
import io.quarkus.gizmo2.creator.ClassCreator;
import io.quarkus.gizmo2.creator.MethodCreator;
import io.quarkus.gizmo2.desc.ClassMethodDesc;
import io.quarkus.gizmo2.desc.ConstructorDesc;
import io.quarkus.gizmo2.desc.FieldDesc;
import io.quarkus.gizmo2.desc.MethodDesc;
import io.quarkus.resteasy.reactive.jackson.runtime.serialisers.GeneratedPropertyAccessor;
import io.quarkus.resteasy.reactive.jackson.runtime.serialisers.GeneratedPropertyMutatorModifier.BeanCreator;
import io.quarkus.resteasy.reactive.jackson.runtime.serialisers.SharedPropertyGetters;
import io.quarkus.resteasy.reactive.jackson.runtime.serialisers.SharedPropertySetters;
import tools.jackson.databind.deser.std.StdValueInstantiator;
import tools.jackson.databind.introspect.AnnotatedWithParams;

/**
 * Emits shared classes for binding and for typed getters and setters. For example, the generated getter
 * for two beans with integer properties has the following shape:
 *
 * <pre>{@code
 * public int intGetter(Object bean, int beanIndex, int index) {
 *     return switch (beanIndex) {
 *         case 0 -> switch (index) {
 *             case 1 -> ((Book) bean).getPages();
 *             default -> throw new IllegalStateException();
 *         };
 *         case 1 -> switch (index) {
 *             case 0 -> ((Movie) bean).duration;
 *             default -> throw new IllegalStateException();
 *         };
 *         default -> throw new IllegalStateException();
 *     };
 * }
 * }</pre>
 *
 * When Jackson builds the serializer, its property writer gets the slot for the exact member Jackson selected.
 * The writer passes that slot to {@code intGetter} for each bean. On deserialization, {@code indexOfSetter}
 * looks up the setter key (e.g. {@code org.acme.Book#setPages:(I)V}) and {@code intSetter} calls the setter.
 * <p>
 * Slots are keyed by exact Java members, not by JSON names, so annotations and mix-ins only decide which member
 * Jackson asks for. Every public instance field and every public no-arg, non-void instance method of the bean and
 * its non-excluded superclasses is a reader, so a mix-in can reveal any of them. A writer is paired with a reader
 * only when it is a {@code setX}/{@code x} setter or a non-final field of exactly the reader's type: setter-only
 * properties and differently typed overloads stay with Jackson.
 */
final class JacksonPropertyAccessorFactory {
    static final String GENERATED = "io.quarkus.generated.jackson.";
    // Bounds the per-kind access methods and the constant pool of the generated class.
    // A bean with more logical properties is left to Jackson; within the limit, extra readers of the same
    // property (e.g. a public field next to its getter) only fill the remaining slots.
    private static final int MAX_PROPERTIES = 2000;
    private static final int MAX_LOOKUP_CASES = 512;
    private static final int ACCESS_GROUP_BITS = 8; // 256 slots per helper keeps hot access methods compilable by HotSpot.
    // A group of eight wide creators can emit up to 128 argument checks, casts and unboxings.
    private static final int MAX_CREATOR_ARGUMENTS = 16;
    private static final String CREATOR_NAME = "io.quarkus.generated.jackson.SharedBeanCreator";
    private static final ConstructorDesc SHARED_CREATOR = ConstructorDesc.of(ClassDesc.of(CREATOR_NAME),
            StdValueInstantiator.class, int.class);
    private static final int CREATOR_SWITCH_BITS = 6; // At most 64 targets per generated method and class.
    private static final Logger LOG = Logger.getLogger(JacksonPropertyAccessorFactory.class);
    private final Gizmo gizmo;
    private final IndexView index;
    private final Predicate<ClassInfo> eligible;

    JacksonPropertyAccessorFactory(ClassOutput output, IndexView index) {
        this(output, index, bean -> true);
    }

    JacksonPropertyAccessorFactory(ClassOutput output, IndexView index, Predicate<ClassInfo> eligible) {
        this.index = index;
        this.eligible = eligible;
        gizmo = Gizmo.create(output);
    }

    private record Member(MethodInfo method, FieldInfo field) {
        /** The Java bean name: {@code pages} for {@code getPages()}, {@code isPages()} and field {@code pages}. */
        String propertyName() {
            if (field != null) {
                return field.name();
            }
            String name = method.name();
            String suffix = hasPrefix(name, "get") ? name.substring(3) : hasPrefix(name, "is") ? name.substring(2) : null;
            return suffix == null ? name : Character.toLowerCase(suffix.charAt(0)) + suffix.substring(1);
        }

        /** Lower is preferred as the one reader that represents its property within the slot budget. */
        int rank() {
            if (field != null) {
                return 2;
            }
            return hasPrefix(method.name(), "get") ? 0 : hasPrefix(method.name(), "is") ? 1 : 3;
        }

        ClassDesc readType() {
            return method == null ? fieldDescOf(field).type() : methodDescOf(method).type().returnType();
        }

        String key() {
            if (method != null) {
                return GeneratedPropertyAccessor.memberKey(method.declaringClass().name().toString(), method.name(),
                        method.descriptor());
            }
            return GeneratedPropertyAccessor.memberKey(field.declaringClass().name().toString(), field.name(),
                    field.descriptor());
        }

        ClassDesc writeType() {
            return method == null ? fieldDescOf(field).type() : methodDescOf(method).type().parameterType(0);
        }

        Expr invoke(BlockCreator b, Expr bean, List<Expr> args) {
            var descriptor = methodDescOf(method);
            return method.declaringClass().isInterface() ? b.invokeInterface(descriptor, bean, args)
                    : b.invokeVirtual(descriptor, bean, args);
        }
    }

    private record Property(int index, int kind, Member reader, Member writer) {
    }

    private record Bean(ClassInfo type, int id, List<Property> properties, List<MethodInfo> creators, int firstCreator) {
    }

    List<List<String>> generateAccessors(Collection<ClassInfo> candidates) {
        List<List<String>> generated = new ArrayList<>();
        int nextId = 0;
        List<MethodInfo> creators = new ArrayList<>();
        List<Bean> group = new ArrayList<>();
        int entries = 0;
        int dispatchBytes = 0;
        int[] counts = new int[GeneratedPropertyAccessor.KIND_CHAR + 1];
        for (ClassInfo bean : candidates.stream().sorted(Comparator.comparing(ClassInfo::name)).toList()) {
            if (!eligible.test(bean)) {
                continue;
            }
            List<Property> properties = properties(bean);
            if (properties.isEmpty()) {
                continue;
            }
            var beanCreators = creators(bean);
            int cost = properties.size() + beanCreators.size();
            Arrays.fill(counts, 0);
            int largestKind = 0;
            for (var property : properties) {
                largestKind = Math.max(largestKind, ++counts[property.kind]);
            }
            // Allow for the outer switch, cast, inner switch and default throw per bean, and
            // a sparse switch entry, casts and invocation per member. Leave room below HotSpot's
            // default 8,000-byte huge-method threshold.
            // A single wide bean gets slot-group helpers inside its shared dispatcher.
            int beanBytes = 48 + 28 * largestKind;
            if (!group.isEmpty() && (group.size() >= 128 || entries + cost > MAX_PROPERTIES
                    || dispatchBytes + beanBytes > 7600)) {
                generated.add(generateGroup(group));
                group.clear();
                entries = 0;
                dispatchBytes = 0;
            }
            group.add(new Bean(bean, nextId++, properties, beanCreators, creators.size()));
            creators.addAll(beanCreators);
            entries += cost;
            dispatchBytes += beanBytes;
        }
        if (!group.isEmpty()) {
            generated.add(generateGroup(group));
        }
        if (!creators.isEmpty()) {
            generateCreatorSwitch(creators);
        }
        return List.copyOf(generated);
    }

    private List<Property> properties(ClassInfo bean) {
        List<Member> readers = new ArrayList<>();
        // Keyed by name and parameter descriptor, e.g. "setPages(I)V".
        Map<String, MethodInfo> setters = new HashMap<>();
        Map<String, FieldInfo> fields = new HashMap<>();
        Set<String> declared = new HashSet<>();
        // Most-derived first, so an overriding method shadows the declaration Jackson no longer reports.
        for (ClassInfo type = bean; type != null; type = superClass(type)) {
            if (type != bean && !eligible.test(type)) {
                continue;
            }
            // Members of a non-public class cannot be linked from the generated class.
            boolean accessible = Modifier.isPublic(type.flags());
            for (FieldInfo field : type.fields()) {
                if (accessible && Modifier.isPublic(field.flags()) && !Modifier.isStatic(field.flags())
                        && !field.isSynthetic()) {
                    readers.add(new Member(null, field));
                    fields.putIfAbsent(field.name(), field);
                }
            }
            for (MethodInfo method : type.methods()) {
                // Bridges are synthetic: Jackson ignores them and reports the bridged method.
                if (method.isConstructor() || Modifier.isStatic(method.flags()) || method.isSynthetic()) {
                    continue;
                }
                if (!accessible || !Modifier.isPublic(method.flags())) {
                    continue;
                }
                boolean returnsVoid = method.returnType().kind() == Type.Kind.VOID;
                if (method.descriptorParametersCount() == 0 && !returnsVoid && declared.add(method.name())) {
                    readers.add(new Member(method, null));
                } else if (method.descriptorParametersCount() == 1 && returnsVoid) {
                    // A setter that returns a value is left to Jackson, which uses what it returns
                    // (SettableBeanProperty#deserializeSetAndReturn).
                    setters.putIfAbsent(method.name() + method.descriptor(), method);
                }
            }
        }

        if (readers.size() > MAX_PROPERTIES) {
            readers = boundedReaders(bean, readers);
        }
        List<Property> properties = new ArrayList<>(readers.size());
        Set<FieldInfo> takenFields = new HashSet<>();
        for (Member reader : readers) {
            ClassDesc type = reader.readType();
            int kind = kindOf(type);
            if (kind >= 0) {
                properties.add(new Property(properties.size(), kind, reader,
                        writer(reader, type, kind, setters, fields, takenFields)));
            }
        }
        return properties;
    }

    private static List<Member> boundedReaders(ClassInfo bean, List<Member> readers) {
        // One preferred reader per Java bean name counts against the limit; the others only fill free slots.
        Map<String, Member> preferred = new LinkedHashMap<>();
        for (Member reader : readers) {
            if (kindOf(reader.readType()) >= 0) {
                preferred.merge(reader.propertyName(), reader,
                        (old, candidate) -> candidate.rank() < old.rank() ? candidate : old);
            }
        }
        if (preferred.size() > MAX_PROPERTIES) {
            LOG.warnf("Skipping the Jackson accessor for %s because it is too large (%d properties)", bean.name(),
                    preferred.size());
            return List.of();
        }
        List<Member> slots = new ArrayList<>(preferred.values());
        Set<Member> chosen = new HashSet<>(slots);
        for (Member reader : readers) {
            if (slots.size() < MAX_PROPERTIES && kindOf(reader.readType()) >= 0 && !chosen.contains(reader)) {
                slots.add(reader);
            }
        }
        return slots;
    }

    /**
     * The setter Jackson would otherwise call reflectively, {@code setFoo(T)} or {@code foo(T)}, else the public field,
     * where {@code T} is exactly the reader's type. A writer already paired with an earlier reader is not reused.
     */
    private Member writer(Member reader, ClassDesc type, int kind, Map<String, MethodInfo> setters,
            Map<String, FieldInfo> fields, Set<FieldInfo> takenFields) {
        if (kind == GeneratedPropertyAccessor.KIND_OBJECT && !canCastTo(type)) {
            return null;
        }
        String name = reader.propertyName();
        String parameter = "(" + type.descriptorString() + ")V";
        MethodInfo setter = setters.remove("set" + Character.toUpperCase(name.charAt(0)) + name.substring(1) + parameter);
        if (setter == null) {
            setter = setters.remove(name + parameter);
        }
        if (setter != null) {
            return new Member(setter, null);
        }
        FieldInfo field = reader.field != null ? reader.field : fields.get(name);
        if (field != null && !Modifier.isFinal(field.flags()) && fieldDescOf(field).type().equals(type)
                && takenFields.add(field)) {
            return new Member(null, field);
        }
        return null;
    }

    private ClassInfo superClass(ClassInfo type) {
        DotName name = type.superName();
        return name == null || JacksonDtoDiscovery.excluded(name) ? null : index.getClassByName(name);
    }

    private static boolean hasPrefix(String name, String prefix) {
        return name.length() > prefix.length() && name.startsWith(prefix);
    }

    private boolean canCastTo(ClassDesc type) {
        while (type.isArray()) {
            type = type.componentType();
        }
        if (type.isPrimitive()) {
            return true;
        }
        // An inherited public setter or field can expose a type inaccessible from the generated class.
        String descriptor = type.descriptorString();
        ClassInfo target = index.getClassByName(descriptor.substring(1, descriptor.length() - 1).replace('/', '.'));
        return target != null && Modifier.isPublic(target.flags());
    }

    /** Erased, as in the descriptor the generated code links against. */
    private static int kindOf(ClassDesc type) {
        String descriptor = type.descriptorString();
        for (Access access : ACCESS) {
            if (access.descriptor.equals(descriptor)) {
                return access.kind;
            }
        }
        if (type.isPrimitive() || type.equals(ConstantDescs.CD_Character)) {
            return -1;
        }
        return GeneratedPropertyAccessor.KIND_OBJECT;
    }

    private record Access(String prefix, Class<?> type, int kind, String descriptor) {
        Access(String prefix, Class<?> type, int kind) {
            this(prefix, type, kind, type.descriptorString());
        }
    }

    private static final List<Access> ACCESS = List.of(
            new Access("string", String.class, GeneratedPropertyAccessor.KIND_STRING),
            new Access("byte", byte.class, GeneratedPropertyAccessor.KIND_BYTE),
            new Access("short", short.class, GeneratedPropertyAccessor.KIND_SHORT),
            new Access("char", char.class, GeneratedPropertyAccessor.KIND_CHAR),
            new Access("int", int.class, GeneratedPropertyAccessor.KIND_INT),
            new Access("long", long.class, GeneratedPropertyAccessor.KIND_LONG),
            new Access("boolean", boolean.class, GeneratedPropertyAccessor.KIND_BOOLEAN),
            new Access("float", float.class, GeneratedPropertyAccessor.KIND_FLOAT),
            new Access("double", double.class, GeneratedPropertyAccessor.KIND_DOUBLE),
            new Access("object", Object.class, GeneratedPropertyAccessor.KIND_OBJECT));

    private List<String> generateGroup(List<Bean> beans) {
        int first = beans.get(0).id;
        var getters = generateSharedAccess(beans, false);
        var setters = generateSharedAccess(beans, true);
        String name = GeneratedPropertyAccessor.bindingClassName(first);
        gizmo.class_(name, cc -> {
            cc.public_();
            cc.final_();
            cc.extends_(GeneratedPropertyAccessor.class);
            cc.constructor(ctor -> {
                ctor.public_();
                var beanClass = ctor.parameter("beanClass", Class.class);
                var beanId = ctor.parameter("beanId", int.class);
                ctor.body(b -> {
                    b.invokeSpecial(ConstructorDesc.of(GeneratedPropertyAccessor.class, Class.class, int.class,
                            SharedPropertyGetters.class, SharedPropertySetters.class), cc.this_(), beanClass, beanId,
                            b.getStaticField(getters), b.getStaticField(setters));
                    b.return_();
                });
            });
            for (String op : List.of("indexOf", "indexOfSetter", "kindOf", "bindCreator")) {
                cc.method(op, mc -> {
                    boolean creator = op.equals("bindCreator");
                    boolean kind = op.equals("kindOf");
                    mc.returning(creator ? StdValueInstantiator.class : int.class);
                    var key = mc.parameter("key", kind ? int.class : String.class);
                    var original = creator ? mc.parameter("original", StdValueInstantiator.class) : null;
                    mc.body(b -> b.switch_(cc.this_().field(FieldDesc.of(GeneratedPropertyAccessor.class, "beanIndex")), sw -> {
                        for (var bean : beans) {
                            if (creator && bean.creators.isEmpty()) {
                                continue;
                            }
                            String helper = op + "$" + bean.id;
                            var target = creator ? bindCreator(cc, helper, bean.creators, bean.firstCreator)
                                    : kind ? cc.staticMethod(helper, m -> {
                                        m.returning(int.class);
                                        var index = m.parameter("index", int.class);
                                        m.body(body -> body.switch_(index, cases -> {
                                            for (Property prop : bean.properties) {
                                                cases.caseOf(prop.index, arm -> arm.return_(Const.of(prop.kind)));
                                            }
                                            cases.default_(arm -> arm.return_(Const.of(-1)));
                                        }));
                                    }) : indexMethod(cc, helper, bean.properties, op.equals("indexOfSetter"));
                            sw.caseOf(bean.id, arm -> arm.return_(creator ? arm.invokeStatic(target, key, original)
                                    : arm.invokeStatic(target, key)));
                        }
                        sw.default_(arm -> arm.return_(creator ? original : Const.of(-1)));
                    }));
                });
            }
        });
        return beans.stream().map(bean -> bean.type.name().toString()).toList();
    }

    private FieldDesc generateSharedAccess(List<Bean> beans, boolean write) {
        var type = ClassDesc.of(GENERATED + (write ? "SharedSetters" : "SharedGetters") + beans.get(0).id);
        Class<?> parent = write ? SharedPropertySetters.class : SharedPropertyGetters.class;
        var singleton = FieldDesc.of(type, "INSTANCE", parent);
        gizmo.class_(type, cc -> {
            cc.public_();
            cc.final_();
            cc.extends_(parent);
            cc.defaultConstructor();
            cc.staticField("INSTANCE", field -> {
                field.public_();
                field.final_();
                field.setType(parent);
            });
            cc.staticInitializer(b -> {
                b.setStaticField(singleton, b.new_(ConstructorDesc.of(type)));
                b.return_();
            });
            for (Access access : ACCESS) {
                String name = access.prefix + (write ? "Setter" : "Getter");
                cc.method(name, mc -> {
                    mc.returning(write ? void.class : access.type);
                    var bean = mc.parameter("bean", Object.class);
                    var id = mc.parameter("beanIndex", int.class);
                    var index = mc.parameter("propertyIndex", int.class);
                    var value = write ? mc.parameter("value", access.type) : null;
                    mc.body(b -> b.switch_(id, sw -> {
                        for (var entry : beans) {
                            var members = entry.properties.stream()
                                    .filter(p -> p.kind == access.kind && (!write || p.writer != null)).toList();
                            if (members.isEmpty()) {
                                continue;
                            }
                            sw.caseOf(entry.id, arm -> {
                                if (members.size() <= (1 << ACCESS_GROUP_BITS)) {
                                    accessSwitch(arm, entry.type, members, access, write, bean, index, value);
                                } else {
                                    String helper = name + "$wide" + entry.id;
                                    var method = cc.staticMethod(helper,
                                            m -> groupedAccess(cc, m, helper, entry.type, members, access, write));
                                    if (write) {
                                        arm.invokeStatic(method, bean, index, value);
                                        arm.return_();
                                    } else {
                                        arm.return_(arm.invokeStatic(method, bean, index));
                                    }
                                }
                            });
                        }
                        sw.default_(arm -> arm.throw_(IllegalStateException.class, "No generated property for this bean"));
                    }));
                });
            }
        });
        return singleton;
    }

    private List<MethodInfo> creators(ClassInfo bean) {
        if (bean.isInterface() || bean.isEnum()) {
            return List.of();
        }
        // Include unannotated factories: a mapper mix-in can select one when it builds the deserializer.
        var creators = bean.methods().stream()
                .filter(m -> Modifier.isPublic(m.flags()) && !m.isSynthetic()
                        && m.descriptorParametersCount() <= MAX_CREATOR_ARGUMENTS
                        && m.parametersCount() == m.descriptorParametersCount())
                .filter(m -> m.isConstructor() ? !Modifier.isAbstract(bean.flags())
                        : Modifier.isStatic(m.flags()) && methodDescOf(m).type().returnType().equals(classDescOf(bean)))
                .filter(this::canInvokeCreator)
                .limit(MAX_LOOKUP_CASES + 1).toList();
        return creators.size() <= MAX_LOOKUP_CASES ? creators : List.of();
    }

    private boolean canInvokeCreator(MethodInfo creator) {
        for (int i = 0; i < creator.parametersCount(); i++) {
            var type = classDescOf(creator.parameterType(i));
            if (!type.equals(ConstantDescs.CD_String) && !canCastTo(type)) {
                return false;
            }
        }
        return true;
    }

    private static MethodDesc bindCreator(ClassCreator cc, String name, List<MethodInfo> creators, int first) {
        return cc.staticMethod(name, mc -> {
            mc.returning(StdValueInstantiator.class);
            var key = mc.parameter("key", String.class);
            var original = mc.parameter("original", StdValueInstantiator.class);
            mc.body(b -> b.switch_(key, sw -> {
                for (int i = 0; i < creators.size(); i++) {
                    int slot = first + i;
                    sw.caseOf(new Member(creators.get(i), null).key(),
                            arm -> arm.return_(arm.new_(SHARED_CREATOR, original, Const.of(slot))));
                }
                sw.default_(arm -> arm.return_(original));
            }));
        });
    }

    /*
     * Every matched deserializer uses the same class. Its create() switches on the bound slot:
     * case 0: return new Book();
     * case 1: return Book.empty();
     * case 2: if (!(args[0] instanceof Integer)) return fallback.call(args);
     * return new Movie((Integer) args[0]);
     * Jackson has already parsed, ordered and buffered the arguments. Check them before invoking user code
     * so Jackson can handle conversions (e.g. primitive widening) without ever retrying a throwing creator.
     * For larger applications the high bits select a static helper, which switches on the remaining slots.
     */
    private void generateCreatorSwitch(List<MethodInfo> creators) {
        gizmo.class_(CREATOR_NAME, cc -> {
            cc.public_();
            cc.final_();
            cc.extends_(BeanCreator.class);
            cc.constructor(ctor -> {
                ctor.public_();
                var original = ctor.parameter("original", StdValueInstantiator.class);
                var index = ctor.parameter("index", int.class);
                ctor.body(b -> {
                    b.invokeSpecial(ConstructorDesc.of(BeanCreator.class, StdValueInstantiator.class, int.class),
                            cc.this_(), original, index);
                    b.return_();
                });
            });
            cc.method("create", mc -> {
                mc.protected_();
                mc.returning(Object.class);
                var args = mc.parameter("args", Object[].class);
                var fallback = mc.parameter("fallback", AnnotatedWithParams.class);
                mc.body(body -> {
                    var index = body.localVar("index", cc.this_().field(FieldDesc.of(BeanCreator.class, "index")));
                    creatorSwitch(body, index, args, fallback, creators, 0);
                });
            });
        });
    }

    private static int creatorShift(List<MethodInfo> creators) {
        int bits = Integer.SIZE - Integer.numberOfLeadingZeros(creators.size() - 1);
        if (bits > CREATOR_SWITCH_BITS) {
            return (bits - 1) / CREATOR_SWITCH_BITS * CREATOR_SWITCH_BITS;
        }
        // Keep 64 small creators together. For wider signatures, split again into eight-slot helpers
        // to keep the generated method below HotSpot's default 8,000-byte huge-method threshold.
        int arguments = 0;
        for (MethodInfo creator : creators) {
            arguments += creator.parametersCount();
            if (arguments > 8 * MAX_CREATOR_ARGUMENTS) {
                return 3;
            }
        }
        return 0;
    }

    private void creatorSwitch(BlockCreator b, Expr index, Expr args, Expr fallback, List<MethodInfo> creators, int first) {
        int shift = creatorShift(creators);
        int stride = 1 << shift;
        b.switch_(shift == 0 ? index : b.ushr(index, shift), sw -> {
            for (int i = 0; i < creators.size(); i += stride) {
                int slot = first + i;
                if (shift == 0) {
                    var creator = creators.get(i);
                    sw.caseOf(slot, arm -> invokeCreator(arm, creator, args, fallback));
                } else {
                    var group = creators.subList(i, Math.min(i + stride, creators.size()));
                    var helper = gizmo.class_(CREATOR_NAME + "$" + shift + "_" + slot, cc -> cc.staticMethod("create", mc -> {
                        mc.returning(Object.class);
                        var id = mc.parameter("index", int.class);
                        var values = mc.parameter("args", Object[].class);
                        var original = mc.parameter("fallback", AnnotatedWithParams.class);
                        mc.body(body -> creatorSwitch(body, id, values, original, group, slot));
                    }));
                    sw.caseOf(slot >>> shift, arm -> arm.return_(arm.invokeStatic(
                            ClassMethodDesc.of(helper, "create", Object.class, int.class, Object[].class,
                                    AnnotatedWithParams.class),
                            index, args, fallback)));
                }
            }
            sw.default_(arm -> arm.throw_(IllegalStateException.class, "No generated Jackson creator for this slot"));
        });
    }

    private static void invokeCreator(BlockCreator b, MethodInfo creator, Expr args, Expr fallback) {
        int count = creator.parametersCount();
        List<Expr> values = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            Type parameter = creator.parameterType(i);
            boolean primitive = parameter.kind() == Type.Kind.PRIMITIVE;
            var target = primitive ? classDescOf(PrimitiveType.box(parameter.asPrimitiveType())) : classDescOf(parameter);
            var value = b.localVar("arg" + i, args.elem(i));
            b.ifNotInstanceOf(value, target, mismatch -> {
                if (primitive) {
                    invokeOriginal(mismatch, fallback, args);
                } else {
                    mismatch.ifNotNull(value, invalid -> invokeOriginal(invalid, fallback, args));
                }
            });
            var cast = b.cast(value, target);
            values.add(b.localVar("value" + i, primitive ? b.unbox(cast) : cast));
        }
        b.return_(creator.isConstructor() ? b.new_(constructorDescOf(creator), values)
                : b.invokeStatic(methodDescOf(creator), values));
    }

    private static void invokeOriginal(BlockCreator b, Expr fallback, Expr args) {
        b.return_(b.invokeVirtual(MethodDesc.of(AnnotatedWithParams.class, "call", Object.class, Object[].class),
                fallback, args));
    }

    private static MethodDesc indexMethod(ClassCreator cc, String name, List<Property> properties, boolean write) {
        List<Property> members = write ? properties.stream().filter(p -> p.writer != null).toList() : properties;
        if (members.size() <= MAX_LOOKUP_CASES) {
            return cc.staticMethod(name, mc -> indexSwitch(mc, members, write));
        }

        // For a wide bean, indexOf probes indexOf$0(key), indexOf$1(key), ... until a helper returns a slot.
        // Partition by entry count so even keys with identical hash codes produce bounded string switches.
        List<MethodDesc> helpers = new ArrayList<>();
        for (int start = 0; start < members.size(); start += MAX_LOOKUP_CASES) {
            var chunk = members.subList(start, Math.min(start + MAX_LOOKUP_CASES, members.size()));
            helpers.add(cc.staticMethod(name + "$" + helpers.size(), mc -> {
                mc.private_();
                indexSwitch(mc, chunk, write);
            }));
        }
        return cc.staticMethod(name, mc -> {
            mc.returning(int.class);
            var key = mc.parameter("key", String.class);
            mc.body(b -> {
                for (MethodDesc helper : helpers) {
                    var slot = b.localVar("slot", b.invokeStatic(helper, key));
                    b.if_(b.ge(slot, 0), found -> found.return_(slot));
                }
                b.return_(Const.of(-1));
            });
        });
    }

    private static <M extends MethodCreator & BodyCreator> void indexSwitch(M mc, List<Property> members, boolean write) {
        mc.returning(int.class);
        var key = mc.parameter("key", String.class);
        mc.body(b -> b.switch_(key, sw -> {
            for (Property prop : members) {
                Member member = write ? prop.writer : prop.reader;
                sw.caseOf(member.key(), arm -> arm.return_(Const.of(prop.index)));
            }
            sw.default_(arm -> arm.return_(Const.of(-1)));
        }));
    }

    private static <M extends MethodCreator & BodyCreator> void groupedAccess(ClassCreator cc, M mc, String name,
            ClassInfo bean, List<Property> properties, Access access, boolean write) {
        mc.returning(write ? void.class : access.type);
        var instance = mc.parameter("bean", Object.class);
        var index = mc.parameter("index", int.class);
        var value = write ? mc.parameter("value", access.type) : null;
        mc.body(b -> b.switch_(b.ushr(index, ACCESS_GROUP_BITS), sw -> {
            for (int start = 0; start < properties.size();) {
                int group = properties.get(start).index >>> ACCESS_GROUP_BITS;
                int end = start + 1;
                while (end < properties.size() && (properties.get(end).index >>> ACCESS_GROUP_BITS) == group) {
                    end++;
                }
                var members = properties.subList(start, end);
                var helper = cc.staticMethod(name + "$" + group, method -> {
                    method.private_();
                    accessSwitch(method, bean, members, access, write);
                });
                sw.caseOf(group, arm -> {
                    if (write) {
                        arm.invokeStatic(helper, instance, index, value);
                        arm.return_();
                    } else {
                        arm.return_(arm.invokeStatic(helper, instance, index));
                    }
                });
                start = end;
            }
            sw.default_(arm -> arm.throw_(IllegalStateException.class, "No generated property for " + bean.name()));
        }));
    }

    private static <M extends MethodCreator & BodyCreator> void accessSwitch(M mc, ClassInfo bean, List<Property> properties,
            Access access, boolean write) {
        mc.returning(write ? void.class : access.type);
        var instance = mc.parameter("bean", Object.class);
        var index = mc.parameter("index", int.class);
        var argument = write ? mc.parameter("value", access.type) : null;
        mc.body(b -> accessSwitch(b, bean, properties, access, write, instance, index, argument));
    }

    private static void accessSwitch(BlockCreator b, ClassInfo bean, List<Property> properties, Access access, boolean write,
            Expr instance, Expr index, Expr argument) {
        var target = b.localVar("target", b.cast(instance, classDescOf(bean)));
        b.switch_(index, sw -> {
            for (Property prop : properties) {
                sw.caseOf(prop.index, arm -> {
                    Member m = write ? prop.writer : prop.reader;
                    ClassInfo owner = m.method != null ? m.method.declaringClass() : m.field.declaringClass();
                    // An explicit cast to the member owner lets the JVM verify this arm without loading
                    // the bean's superclass chain. Other beans in the group can have optional supertypes.
                    Expr receiver = owner.name().equals(bean.name()) ? target : arm.cast(target, classDescOf(owner));
                    if (write) {
                        Expr value = argument;
                        if (access.type == Object.class) {
                            value = arm.cast(value, m.writeType());
                        }
                        if (m.method == null) {
                            arm.set(receiver.field(fieldDescOf(m.field)), value);
                        } else {
                            m.invoke(arm, receiver, List.of(value));
                        }
                        arm.return_();
                    } else {
                        arm.return_(m.method == null ? receiver.field(fieldDescOf(m.field))
                                : m.invoke(arm, receiver, List.of()));
                    }
                });
            }
            sw.default_(arm -> arm.throw_(IllegalStateException.class, "No generated property for " + bean.name()));
        });

    }
}
