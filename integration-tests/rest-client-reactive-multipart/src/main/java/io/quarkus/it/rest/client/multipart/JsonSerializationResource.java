package io.quarkus.it.rest.client.multipart;

import jakarta.inject.Inject;

import io.quarkus.it.rest.client.multipart.model.CodecProbe;
import io.quarkus.it.rest.client.multipart.model.ContainerDTO;
import io.quarkus.it.rest.client.multipart.model.Dog;
import io.quarkus.it.rest.client.multipart.model.NestedInterface;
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
        return "probe.getter=" + CodecProbe.lastGetterCaller + "\n"
                + "probe.setter=" + CodecProbe.lastSetterCaller + "\n"
                + "ser.CodecProbe=" + mapper._serializationContext().findTypedValueSerializer(CodecProbe.class, true)
                        .getClass().getName()
                + "\n"
                + "deser.CodecProbe=" + mapper._deserializationContext()
                        .findRootValueDeserializer(mapper.constructType(CodecProbe.class)).getClass().getName()
                + "\n";
    }
}
