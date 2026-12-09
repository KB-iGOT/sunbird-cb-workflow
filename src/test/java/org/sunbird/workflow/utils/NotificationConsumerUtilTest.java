package org.sunbird.workflow.utils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.sunbird.workflow.config.Configuration;
import org.sunbird.workflow.config.Constants;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationConsumerUtilTest {

    @Mock
    private CassandraOperation cassandraOperation;

    @Mock
    private Configuration configuration;

    @Test
    void testGetCourseAttributes_returnsCourseNameFromHierarchy() {
        String courseId = "course123";
        Map<String, Object> cassandraRecord = new HashMap<>();
        cassandraRecord.put("hierarchy", "{\"name\":\"Demo Course\"}");
        cassandraRecord.put("identifier", courseId);

        when(configuration.getEnvHierarchyKeystoreKeyspaceName()).thenReturn("keyspace");
        when(cassandraOperation.getRecordsByProperties(anyString(), anyString(), any(), any()))
                .thenReturn(List.of(cassandraRecord));

        Map<String, Object> result = NotificationConsumerUtil.getCourseAttributes(cassandraOperation, configuration, courseId);

        assertEquals("Demo Course", result.get(Constants.COURSE_NAME));
    }

    @Test
    void testPrivateConstructor() throws Exception {
        var constructor = NotificationConsumerUtil.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        org.junit.jupiter.api.Assertions.assertNotNull(constructor.newInstance());
    }
}
