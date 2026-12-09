package org.sunbird.workflow.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class CassandraPropertyReaderTest {

    @Test
    void testGetInstance_returnsSingleton() {
        CassandraPropertyReader instance1 = CassandraPropertyReader.getInstance();
        CassandraPropertyReader instance2 = CassandraPropertyReader.getInstance();

        assertNotNull(instance1);
        assertSame(instance1, instance2);
    }

    @Test
    void testReadProperty_knownKey_returnsMappedValue() {
        CassandraPropertyReader reader = CassandraPropertyReader.getInstance();
        assertEquals("contexttype", reader.readProperty("contextType"));
    }

    @Test
    void testReadProperty_unknownKey_returnsKeyItself() {
        CassandraPropertyReader reader = CassandraPropertyReader.getInstance();
        String unknownKey = "someCompletelyUnknownPropertyKey";
        assertEquals(unknownKey, reader.readProperty(unknownKey));
    }
}
