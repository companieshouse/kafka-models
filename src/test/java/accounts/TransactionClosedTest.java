package accounts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import consumer.deserialization.AvroDeserializer;
import consumer.serialization.AvroSerializer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import org.apache.avro.AvroMissingFieldException;
import org.apache.avro.Schema;
import org.apache.avro.SchemaCompatibility;
import org.apache.avro.generic.GenericData;
import org.apache.avro.generic.GenericDatumWriter;
import org.apache.avro.generic.GenericRecord;
import org.apache.avro.io.BinaryEncoder;
import org.apache.avro.io.DecoderFactory;
import org.apache.avro.io.EncoderFactory;
import org.apache.avro.specific.SpecificDatumReader;
import org.junit.jupiter.api.Test;

class TransactionClosedTest {

    private static final Schema OLD_SCHEMA = new Schema.Parser().parse(
            "{\"type\":\"record\",\"name\":\"transaction_closed\",\"namespace\":\"accounts\",\"fields\":["
                    + "{\"name\":\"attempt\",\"type\":\"int\"},"
                    + "{\"name\":\"transaction_url\",\"type\":\"string\"}]}");
    private static final String TRANSACTION_URL = "/transactions/123";

    @Test
    void schemaPreservesExistingFieldsAndAddsOptionalPolicy() {
        Schema schema = transaction_closed.getClassSchema();
        assertEquals(List.of("attempt", "transaction_url", "submission_policy"),
                schema.getFields().stream().map(Schema.Field::name).toList());
        assertEquals(Schema.Type.INT, schema.getField("attempt").schema().getType());
        assertEquals(Schema.Type.STRING, schema.getField("transaction_url").schema().getType());

        Schema.Field policyField = schema.getField("submission_policy");
        assertEquals(Schema.Type.UNION, policyField.schema().getType());
        assertEquals(2, policyField.schema().getTypes().size());
        assertEquals(Schema.Type.NULL, policyField.schema().getTypes().get(0).getType());
        assertNull(GenericData.get().getDefaultValue(policyField));
        Schema policySchema = policyField.schema().getTypes().get(1);
        assertEquals(Schema.Type.RECORD, policySchema.getType());
        assertEquals(List.of("data"), policySchema.getFields().stream().map(Schema.Field::name).toList());
        Schema.Field dataField = policySchema.getField("data");
        assertEquals(Schema.Type.STRING, dataField.schema().getType());
        assertFalse(dataField.hasDefaultValue());
        assertEquals(SchemaCompatibility.SchemaCompatibilityType.COMPATIBLE,
                SchemaCompatibility.checkReaderWriterCompatibility(schema, OLD_SCHEMA).getType());
    }

    @Test
    void roundTripsPolicyContainingExtensibleJson() {
        String json = "{\"submission_type\":\"accounts\",\"additional\":{\"enabled\":true}}";
        submission_policy policy = submission_policy.newBuilder().setData(json).build();
        transaction_closed event = transaction_closed.newBuilder()
                .setAttempt(3)
                .setTransactionUrl(TRANSACTION_URL)
                .setSubmissionPolicy(policy)
                .build();

        byte[] bytes = new AvroSerializer().serialize(null, event);
        transaction_closed actual = new AvroDeserializer<>(transaction_closed.class).deserialize(null, bytes);

        assertEquals(3, actual.getAttempt());
        assertEquals(TRANSACTION_URL, actual.getTransactionUrl());
        assertEquals(json, actual.getSubmissionPolicy().getData());
    }

    @Test
    void roundTripsEventWithoutPolicy() {
        transaction_closed event = transaction_closed.newBuilder()
                .setAttempt(2)
                .setTransactionUrl(TRANSACTION_URL)
                .build();

        byte[] bytes = new AvroSerializer().serialize(null, event);
        transaction_closed actual = new AvroDeserializer<>(transaction_closed.class).deserialize(null, bytes);

        assertEquals(2, actual.getAttempt());
        assertEquals(TRANSACTION_URL, actual.getTransactionUrl());
        assertNull(actual.getSubmissionPolicy());
    }

    @Test
    void policyRequiresData() {
        assertThrows(AvroMissingFieldException.class, () -> submission_policy.newBuilder().build());
    }

    @Test
    void readsOldWriterSchemaWithNullPolicy() throws IOException {
        GenericRecord oldEvent = new GenericData.Record(OLD_SCHEMA);
        oldEvent.put("attempt", 1);
        oldEvent.put("transaction_url", TRANSACTION_URL);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        BinaryEncoder encoder = EncoderFactory.get().binaryEncoder(output, null);
        new GenericDatumWriter<GenericRecord>(OLD_SCHEMA).write(oldEvent, encoder);
        encoder.flush();

        SpecificDatumReader<transaction_closed> reader =
                new SpecificDatumReader<>(OLD_SCHEMA, transaction_closed.getClassSchema());
        transaction_closed actual = reader.read(null, DecoderFactory.get().binaryDecoder(output.toByteArray(), null));

        assertEquals(1, actual.getAttempt());
        assertEquals(TRANSACTION_URL, actual.getTransactionUrl());
        assertNull(actual.getSubmissionPolicy());
    }
}
