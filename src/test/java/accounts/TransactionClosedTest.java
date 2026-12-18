package accounts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import consumer.deserialization.AvroDeserializer;
import consumer.exception.NonRetryableErrorException;
import consumer.serialization.AvroSerializer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import org.apache.avro.Schema;
import org.apache.avro.SchemaCompatibility;
import org.apache.avro.generic.GenericData;
import org.apache.avro.generic.GenericDatumWriter;
import org.apache.avro.generic.GenericRecord;
import org.apache.avro.io.BinaryEncoder;
import org.apache.avro.io.EncoderFactory;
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
        assertEquals(Schema.Type.UNION, dataField.schema().getType());
        assertEquals(2, dataField.schema().getTypes().size());
        assertEquals(Schema.Type.NULL, dataField.schema().getTypes().get(0).getType());
        assertEquals(Schema.Type.STRING, dataField.schema().getTypes().get(1).getType());
        assertNull(GenericData.get().getDefaultValue(dataField));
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

        transaction_closed resolved = new AvroDeserializer<>(transaction_closed.class)
                .deserialize(null, bytes, transaction_closed.getClassSchema());
        assertEquals(3, resolved.getAttempt());
        assertEquals(TRANSACTION_URL, resolved.getTransactionUrl());
        assertEquals(json, resolved.getSubmissionPolicy().getData());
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
    void roundTripsPolicyWithNullData() {
        transaction_closed event = transaction_closed.newBuilder()
                .setAttempt(2)
                .setTransactionUrl(TRANSACTION_URL)
                .setSubmissionPolicy(submission_policy.newBuilder().build())
                .build();

        byte[] bytes = new AvroSerializer().serialize(null, event);
        transaction_closed actual = new AvroDeserializer<>(transaction_closed.class)
                .deserialize(null, bytes, transaction_closed.getClassSchema());

        assertEquals(2, actual.getAttempt());
        assertEquals(TRANSACTION_URL, actual.getTransactionUrl());
        assertNull(actual.getSubmissionPolicy().getData());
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

        transaction_closed actual = new AvroDeserializer<>(transaction_closed.class)
                .deserialize(null, output.toByteArray(), OLD_SCHEMA);

        assertEquals(1, actual.getAttempt());
        assertEquals(TRANSACTION_URL, actual.getTransactionUrl());
        assertNull(actual.getSubmissionPolicy());
    }

    @Test
    void rejectsTruncatedEventWhenWriterSchemaIsProvided() {
        transaction_closed event = transaction_closed.newBuilder()
                .setAttempt(2)
                .setTransactionUrl(TRANSACTION_URL)
                .build();
        byte[] bytes = new AvroSerializer().serialize(null, event);
        byte[] truncated = Arrays.copyOf(bytes, bytes.length - 1);

        assertThrows(NonRetryableErrorException.class, () -> new AvroDeserializer<>(transaction_closed.class)
                .deserialize(null, truncated, transaction_closed.getClassSchema()));
    }

    @Test
    void rejectsMissingWriterSchema() {
        assertThrows(NullPointerException.class, () -> new AvroDeserializer<>(transaction_closed.class)
                .deserialize(null, new byte[0], null));
    }
}
