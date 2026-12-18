package consumer.deserialization;

import java.util.Objects;
import org.apache.avro.Schema;
import org.apache.avro.io.DatumReader;
import org.apache.avro.io.Decoder;
import org.apache.avro.io.DecoderFactory;
import org.apache.avro.reflect.ReflectData;
import org.apache.avro.reflect.ReflectDatumReader;
import org.apache.kafka.common.serialization.Deserializer;

import consumer.exception.NonRetryableErrorException;

public class AvroDeserializer<T> implements Deserializer<T> {
    
    Class<T> avroClass;

    public AvroDeserializer(Class<T> avroClass) {
        this.avroClass = avroClass;
    }

    @Override
    public T deserialize(String topic, byte[] data) {
        try {
            Decoder decoder = DecoderFactory.get().binaryDecoder(data, null);
            DatumReader<T> reader = new ReflectDatumReader<>(avroClass);
            return reader.read(null, decoder);
        } catch (Exception ex) {
            throw new NonRetryableErrorException(ex);
        }
    }

    public T deserialize(String topic, byte[] data, Schema writerSchema) {
        Objects.requireNonNull(writerSchema, "writerSchema");
        try {
            ReflectData model = new ReflectData(avroClass.getClassLoader());
            DatumReader<T> reader = new ReflectDatumReader<>(writerSchema, model.getSchema(avroClass), model);
            Decoder decoder = DecoderFactory.get().binaryDecoder(data, null);
            return reader.read(null, decoder);
        } catch (Exception ex) {
            throw new NonRetryableErrorException(ex);
        }
    }
}