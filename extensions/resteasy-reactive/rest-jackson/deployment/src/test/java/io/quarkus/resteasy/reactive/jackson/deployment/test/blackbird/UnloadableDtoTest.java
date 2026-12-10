package io.quarkus.resteasy.reactive.jackson.deployment.test.blackbird;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

import org.jboss.shrinkwrap.api.asset.ByteArrayAsset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;

/**
 * A DTO reached from an endpoint signature that cannot be loaded at build time (as with a type of an absent optional
 * dependency) is skipped with a debug message; the build does not fail and the other endpoints work.
 * <p>
 * The classes involved exist only in the application, as class files written here: a resource whose endpoint returns
 * {@code GeneratedHolder}, whose field type {@code GeneratedUnloadable} names an interface as its superclass, so
 * loading it fails with {@link IncompatibleClassChangeError}, a {@link LinkageError}. Compiled test classes cannot
 * serve: they stay visible to the build's class loader and win over a class file of the same name in the application.
 * A superclass that exists nowhere cannot serve either: ArC fails the build first, as the superclass is not indexed.
 */
public class UnloadableDtoTest {

    private static final String PACKAGE = "io/quarkus/resteasy/reactive/jackson/deployment/test/blackbird/";
    private static final String RESOURCE = PACKAGE + "GeneratedResource";
    private static final String HOLDER = PACKAGE + "GeneratedHolder";
    private static final String UNLOADABLE = PACKAGE + "GeneratedUnloadable";

    @RegisterExtension
    static final QuarkusExtensionTest TEST = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(Resource.class, Loadable.class)
                    .add(new ByteArrayAsset(resource()), RESOURCE + ".class")
                    .add(new ByteArrayAsset(holder()), HOLDER + ".class")
                    .add(new ByteArrayAsset(unloadable()), UNLOADABLE + ".class"))
            .overrideConfigKey("quarkus.rest.jackson.optimization.enable-reflection-free-serializers", "true")
            .overrideConfigKey(
                    "quarkus.log.category.\"io.quarkus.resteasy.reactive.jackson.deployment.processor\".level", "DEBUG")
            .setLogRecordPredicate(record -> record.getMessage() != null
                    && record.getMessage().contains("cannot be loaded at build time"))
            .assertLogRecords(records -> assertThat(records)
                    .anySatisfy(record -> assertThat(record.getMessage()).contains(UNLOADABLE.replace('/', '.'))
                            .contains(IncompatibleClassChangeError.class.getName())));

    @Test
    void otherEndpointsWork() {
        RestAssured.get("/unloadable/loadable").then().statusCode(200).body("name", org.hamcrest.Matchers.is("ok"));
    }

    /** {@code @Path("/generated") public class GeneratedResource { @GET @Path("holder") GeneratedHolder holder() } } */
    private static byte[] resource() {
        ClassWriter writer = start(RESOURCE, "java/lang/Object");
        AnnotationVisitor path = writer.visitAnnotation("Ljakarta/ws/rs/Path;", true);
        path.visit("value", "/generated");
        path.visitEnd();
        MethodVisitor method = writer.visitMethod(Opcodes.ACC_PUBLIC, "holder", "()L" + HOLDER + ";", null, null);
        method.visitAnnotation("Ljakarta/ws/rs/GET;", true).visitEnd();
        path = method.visitAnnotation("Ljakarta/ws/rs/Path;", true);
        path.visit("value", "holder");
        path.visitEnd();
        method.visitCode();
        method.visitInsn(Opcodes.ACONST_NULL);
        method.visitInsn(Opcodes.ARETURN);
        method.visitMaxs(0, 0);
        method.visitEnd();
        return end(writer);
    }

    /** {@code public class GeneratedHolder { public GeneratedUnloadable unloadable; } } */
    private static byte[] holder() {
        ClassWriter writer = start(HOLDER, "java/lang/Object");
        writer.visitField(Opcodes.ACC_PUBLIC, "unloadable", "L" + UNLOADABLE + ";", null, null).visitEnd();
        return end(writer);
    }

    /** {@code public class GeneratedUnloadable extends Runnable {} }, which the JVM refuses to load */
    private static byte[] unloadable() {
        return end(start(UNLOADABLE, "java/lang/Runnable"));
    }

    private static ClassWriter start(String name, String superclass) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, name, null, superclass, null);
        return writer;
    }

    private static byte[] end(ClassWriter writer) {
        MethodVisitor constructor = writer.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        constructor.visitCode();
        constructor.visitVarInsn(Opcodes.ALOAD, 0);
        constructor.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        constructor.visitInsn(Opcodes.RETURN);
        constructor.visitMaxs(0, 0);
        constructor.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    @Path("/unloadable")
    public static class Resource {
        @GET
        @Path("loadable")
        public Loadable loadable() {
            return new Loadable();
        }
    }

    public static class Loadable {
        public String name = "ok";
    }
}
