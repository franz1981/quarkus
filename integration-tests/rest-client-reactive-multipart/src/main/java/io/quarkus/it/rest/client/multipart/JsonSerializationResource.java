package io.quarkus.it.rest.client.multipart;

import jakarta.inject.Inject;

import io.quarkus.it.rest.client.multipart.model.CodecProbe;
import io.quarkus.it.rest.client.multipart.model.ContainerDTO;
import io.quarkus.it.rest.client.multipart.model.Dog;
import io.quarkus.it.rest.client.multipart.model.NestedInterface;
import io.quarkus.it.rest.client.multipart.model.Veterinarian;
import tools.jackson.databind.json.JsonMapper;

public class JsonSerializationResource extends AbstractJsonSerializationResource {

    @Inject
    JsonMapper mapper;

    @Override
    public Dog echoDog(Dog dog) {
        return dog;
    }

    @Override
    public ContainerDTO interfaceTest() {
        return new ContainerDTO(NestedInterface.INSTANCE);
    }

    @Override
    public CodecProbe echoCodecProbe(CodecProbe probe) {
        return probe;
    }

    @Override
    public String codecs() {
        StringBuilder report = new StringBuilder();
        report.append("probe.getter=").append(CodecProbe.lastGetterCaller).append('\n');
        report.append("probe.setter=").append(CodecProbe.lastSetterCaller).append('\n');
        for (Class<?> type : new Class<?>[] { CodecProbe.class, Dog.class, Veterinarian.class, ContainerDTO.class }) {
            report.append("ser.").append(type.getSimpleName()).append('=')
                    .append(mapper._serializationContext().findTypedValueSerializer(type, true).getClass().getName())
                    .append('\n');
            report.append("deser.").append(type.getSimpleName()).append('=')
                    .append(mapper._deserializationContext().findRootValueDeserializer(mapper.constructType(type))
                            .getClass().getName())
                    .append('\n');
        }
        return report.toString();
    }
}
