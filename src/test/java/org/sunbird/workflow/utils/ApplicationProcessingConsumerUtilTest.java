package org.sunbird.workflow.utils;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.logging.log4j.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class ApplicationProcessingConsumerUtilTest {

    @Mock
    private Logger logger;

    @SuppressWarnings("unchecked")
    private final Consumer<String> processApplicationMessage = mock(Consumer.class);

    @Test
    void testProcessMessage_validData_invokesConsumerAsynchronously() {
        ConsumerRecord<String, String> consumerRecord = new ConsumerRecord<>("topic", 0, 0L, "key", "payload");

        ApplicationProcessingConsumerUtil.processMessage(consumerRecord, logger, processApplicationMessage);

        verify(processApplicationMessage, timeout(2000)).accept("payload");
        verifyNoInteractions(logger);
    }

    @Test
    void testProcessMessage_blankData_logsErrorAndSkipsConsumer() {
        ConsumerRecord<String, String> consumerRecord = new ConsumerRecord<>("topic", 0, 0L, "key", "  ");

        ApplicationProcessingConsumerUtil.processMessage(consumerRecord, logger, processApplicationMessage);

        verify(logger).error("Error in Application Consumer: Invalid Kafka Msg");
        verifyNoInteractions(processApplicationMessage);
    }

    @Test
    void testProcessMessage_exceptionWhileReadingValue_isCaughtAndLogged() {
        ConsumerRecord<String, String> consumerRecord = mock(ConsumerRecord.class);
        org.mockito.Mockito.when(consumerRecord.value()).thenThrow(new RuntimeException("boom"));

        assertDoesNotThrow(() -> ApplicationProcessingConsumerUtil.processMessage(consumerRecord, logger, processApplicationMessage));

        verify(logger).error(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(RuntimeException.class));
        verifyNoInteractions(processApplicationMessage);
    }
}
