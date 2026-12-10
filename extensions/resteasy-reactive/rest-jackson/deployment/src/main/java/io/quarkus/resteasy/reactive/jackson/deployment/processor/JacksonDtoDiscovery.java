package io.quarkus.resteasy.reactive.jackson.deployment.processor;

import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import org.jboss.jandex.ClassInfo;
import org.jboss.jandex.DotName;
import org.jboss.jandex.FieldInfo;
import org.jboss.jandex.IndexView;
import org.jboss.jandex.MethodInfo;
import org.jboss.jandex.Type;

import com.fasterxml.jackson.annotation.JsonCreator;

import io.quarkus.resteasy.reactive.common.deployment.QuarkusResteasyReactiveDotNames;

/** Finds possible DTOs in endpoint and bean member signatures. Databind selects the actual properties at runtime. */
final class JacksonDtoDiscovery {
    private static final Predicate<DotName> EXCLUDED_TYPES = QuarkusResteasyReactiveDotNames.IGNORE_TYPE_FOR_REFLECTION_PREDICATE;
    private static final DotName KOTLIN_METADATA = DotName.createSimple("kotlin.Metadata");

    private final IndexView index;
    private final Deque<ClassInfo> pending = new ArrayDeque<>();
    private final Set<DotName> visited = new HashSet<>();
    private final Set<DotName> scanned = new HashSet<>();
    private final List<ClassInfo> candidates = new ArrayList<>();

    JacksonDtoDiscovery(IndexView index) {
        this.index = index;
    }

    List<ClassInfo> discoverTypes(Collection<Type> roots) {
        for (Type root : roots) {
            visitType(root);
        }
        while (!pending.isEmpty()) {
            scan(pending.removeFirst());
        }
        return candidates;
    }

    private void visitType(Type type) {
        switch (type.kind()) {
            case ARRAY -> visitType(type.asArrayType().constituent());
            case WILDCARD_TYPE -> {
                var wildcard = type.asWildcardType();
                visitType(wildcard.superBound() == null ? wildcard.extendsBound() : wildcard.superBound());
            }
            case TYPE_VARIABLE -> {
                for (Type bound : type.asTypeVariable().bounds()) {
                    visitType(bound);
                }
            }
            case PARAMETERIZED_TYPE, CLASS -> {
                // A raw declaration is scanned once, but each use site can contribute different DTO arguments.
                visitTypeArguments(type);
                enqueue(type.name());
            }
            default -> {
                // Primitives, void and unresolved or recursive type-variable references introduce no DTO.
            }
        }
    }

    private void enqueue(DotName name) {
        if (!visited.add(name) || excluded(name)) {
            return;
        }
        ClassInfo bean = index.getClassByName(name);
        if (bean == null || bean.isEnum() || bean.isAnnotation() || bean.hasDeclaredAnnotation(KOTLIN_METADATA)) {
            return;
        }
        if (Modifier.isPublic(bean.flags()) && !bean.isAbstract() && !bean.isInterface()) {
            candidates.add(bean);
        }
        pending.add(bean);
        if (bean.isSealed()) {
            for (DotName subtype : bean.permittedSubclasses()) {
                enqueue(subtype);
            }
        }
    }

    private void scan(ClassInfo bean) {
        if (!scanned.add(bean.name())) {
            return;
        }
        for (FieldInfo field : bean.fields()) {
            if (!Modifier.isStatic(field.flags()) && !field.isSynthetic()) {
                visitType(field.type());
            }
        }
        for (MethodInfo method : bean.methods()) {
            if (method.isSynthetic() || method.isBridge()) {
                continue;
            }
            if ((method.isConstructor() && Modifier.isPublic(method.flags()))
                    || method.hasDeclaredAnnotation(JsonCreator.class)) {
                for (int i = 0; i < method.parametersCount(); i++) {
                    visitType(method.parameterType(i));
                }
            } else if (Modifier.isPublic(method.flags()) && !Modifier.isStatic(method.flags())) {
                if (method.parametersCount() == 0) {
                    visitType(method.returnType());
                } else if (method.parametersCount() == 1 && method.returnType().kind() == Type.Kind.VOID) {
                    visitType(method.parameterType(0));
                }
            }
        }
        scanSupertype(bean.superClassType());
        for (Type iface : bean.interfaceTypes()) {
            scanSupertype(iface);
        }
    }

    private void scanSupertype(Type type) {
        if (type != null) {
            visitTypeArguments(type);
            if (!excluded(type.name())) {
                ClassInfo parent = index.getClassByName(type.name());
                if (parent != null && !parent.hasDeclaredAnnotation(KOTLIN_METADATA)) {
                    scan(parent);
                }
            }
        }
    }

    private void visitTypeArguments(Type type) {
        if (type.kind() == Type.Kind.PARAMETERIZED_TYPE) {
            for (Type argument : type.asParameterizedType().arguments()) {
                visitType(argument);
            }
        }
    }

    static boolean excluded(DotName name) {
        // REST reflection also includes BigInteger and BigDecimal, but accessors cannot be defined in java.*.
        return name.toString().startsWith("java.")
                || EXCLUDED_TYPES.test(name);
    }
}
