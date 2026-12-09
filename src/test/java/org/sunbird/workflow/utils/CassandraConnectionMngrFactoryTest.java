package org.sunbird.workflow.utils;

import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class CassandraConnectionMngrFactoryTest {

    @Test
    void testGetInstance_returnsSingletonCassandraConnectionManagerImpl() {
        // CassandraConnectionManagerImpl's real constructor opens a real Cassandra
        // connection, which is not available in this test environment, so the
        // construction is intercepted the same way CassandraOperationImplTest/
        // CassandraOperationImpl2Test avoid it (via mockStatic on this factory).
        // Here we instead intercept the constructor itself with mockConstruction,
        // since getInstance() is the one call site that genuinely exercises the
        // factory's own lazy-holder singleton logic.
        try (MockedConstruction<CassandraConnectionManagerImpl> mocked =
                     Mockito.mockConstruction(CassandraConnectionManagerImpl.class)) {

            CassandraConnectionManager instance1 = CassandraConnectionMngrFactory.getInstance();
            CassandraConnectionManager instance2 = CassandraConnectionMngrFactory.getInstance();

            assertNotNull(instance1);
            assertSame(instance1, instance2);
        }
    }

    @Test
    void testPrivateConstructor() throws Exception {
        var constructor = CassandraConnectionMngrFactory.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        assertNotNull(constructor.newInstance());
    }
}
