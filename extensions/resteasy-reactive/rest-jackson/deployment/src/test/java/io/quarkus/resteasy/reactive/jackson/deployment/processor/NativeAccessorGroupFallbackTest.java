package io.quarkus.resteasy.reactive.jackson.deployment.processor;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.constant.ClassDesc;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

import jakarta.ws.rs.core.MediaType;

import org.jboss.shrinkwrap.api.asset.ByteArrayAsset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.builder.BuildContext;
import io.quarkus.deployment.builditem.nativeimage.NativeMinimalJavaVersionBuildItem;
import io.quarkus.deployment.pkg.builditem.NativeImageSourceJarBuildItem;
import io.quarkus.gizmo2.ClassOutput;
import io.quarkus.gizmo2.Const;
import io.quarkus.gizmo2.Gizmo;
import io.quarkus.resteasy.reactive.jackson.deployment.test.LiveReloadDto;
import io.quarkus.resteasy.reactive.jackson.runtime.serialisers.GeneratedPropertyAccessor;
import io.quarkus.test.ProdModeTestBuildStep;
import io.quarkus.test.QuarkusProdModeTest;

@EnabledIfSystemProperty(named = "native", matches = "true")
public class NativeAccessorGroupFallbackTest {
    @RegisterExtension
    static final QuarkusProdModeTest app = new QuarkusProdModeTest()
            .withApplicationRoot(jar -> {
                jar.addClasses(NativeDispatchResource.class, NativeDispatchResource.Values.class, LiveReloadDto.class);
                // Give Affected its own dispatcher group. These public methods are invisible to Jackson.
                Gizmo.create((path, bytes) -> jar.add(new ByteArrayAsset(bytes), path))
                        .class_(NativeDispatchResource.Affected.class.getName(), cc -> {
                            cc.public_();
                            cc.extends_(ClassDesc.of(LiveReloadDto.class.getName()));
                            cc.defaultConstructor();
                            for (int i = 0; i < 300; i++) {
                                cc.method("padding" + i, m -> {
                                    m.public_();
                                    m.returning(int.class);
                                    m.body(b -> b.return_(Const.of(0)));
                                });
                            }
                        });
            })
            .overrideConfigKey("quarkus.rest.jackson.optimization.enable-reflection-free-serializers", "true")
            .addBuildChainCustomizerEntries(new QuarkusProdModeTest.BuildChainCustomizerEntry(
                    FailFirstBinding.class, List.of(NativeMinimalJavaVersionBuildItem.class),
                    List.of(NativeImageSourceJarBuildItem.class)))
            .setBuildNative(true).setRun(true);

    @Test
    void unavailableGroupFallsBackAndHealthyGroupKeepsGeneratedReadsAndWrites() {
        given().contentType(MediaType.APPLICATION_JSON)
                .body("{\"affected\":{\"label\":\"a\"},\"healthy\":{\"label\":\"b\"}}").post("/dispatch")
                .then().statusCode(200)
                .body("affected.label", is("a/fallback/fallback/fallback"))
                .body("healthy.label", is("b/generated/generated/generated"));
    }

    /** Inject a registration-time failure after augmentation and before native-image links the application. */
    public static class FailFirstBinding extends ProdModeTestBuildStep {
        public FailFirstBinding(Map<String, Object> context) {
            super(context);
        }

        @Override
        public void execute(BuildContext context) {
            try (var jar = FileSystems.newFileSystem(context.consume(NativeImageSourceJarBuildItem.class).getPath())) {
                String binding = GeneratedPropertyAccessor.bindingClassName(0);
                Files.delete(jar.getPath("/" + binding.replace('.', '/') + ".class"));
                Gizmo.create(ClassOutput.fileWriter(jar.getPath("/"))).class_(binding, cc -> {
                    cc.public_();
                    cc.extends_(GeneratedPropertyAccessor.class);
                    cc.constructor(ctor -> {
                        ctor.public_();
                        ctor.parameter("bean", Class.class);
                        ctor.parameter("id", int.class);
                        ctor.body(b -> b.throw_(NoClassDefFoundError.class, "test-only missing optional dependency"));
                    });
                    cc.method("kindOf", m -> {
                        m.returning(int.class);
                        m.parameter("property", int.class);
                        m.body(b -> b.return_(Const.of(-1)));
                    });
                });
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }
}
