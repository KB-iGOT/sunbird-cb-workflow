package org.sunbird.workflow.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.util.ReflectionUtils;
import org.springframework.web.multipart.MultipartFile;
import org.sunbird.workflow.config.Configuration;
import org.sunbird.workflow.config.Constants;
import org.sunbird.workflow.exception.ApplicationException;
import org.sunbird.workflow.models.*;
import org.sunbird.workflow.postgres.entity.WfStatusEntity;
import org.sunbird.workflow.postgres.repo.WfStatusRepo;
import org.sunbird.workflow.producer.Producer;
import org.sunbird.workflow.service.impl.BPWorkFlowServiceImpl;
import org.sunbird.workflow.service.impl.RequestServiceImpl;
import org.sunbird.workflow.utils.AccessTokenValidator;
import org.sunbird.workflow.utils.CassandraOperation;
import org.sunbird.workflow.utils.UserUtil;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BPWorkFlowServiceImplTest {

    @Spy
    @InjectMocks
    private BPWorkFlowServiceImpl bpWorkFlowService  ;

    @Mock
    private Workflowservice workflowservice;

    @Mock
    private WfStatusRepo wfStatusRepo;

    @Mock
    private AccessTokenValidator accessTokenValidator;

    @Spy
    private Logger logger = LoggerFactory.getLogger(BPWorkFlowServiceImplTest.class);

    @Mock
    private CassandraOperation cassandraOperation;
    @Mock
    private RequestServiceImpl requestServiceImpl;
    @Mock
    private Configuration configuration;
    @Mock
    private ObjectMapper mapper;
    @Mock
    private Producer producer;
    @Mock
    private ContentReadService contentReadService;

    @Mock
    private UserUtil userUtils;

    @Mock
    private org.sunbird.workflow.utils.ElasticsearchServiceManager elasticsearchServiceManager;

    private WfRequest wfRequest;
    private Response mockResponse;

    private final String rootOrg = "root-org";
    private final String org = "org";
    private final String wfId = "wf123";
    private final String applicationId = "app123";
    private static final String COURSE_ID = "course123";
    private static final String BATCH_ID = "batch456";
    private static final String USER_ID = "user789";
    private static final String ROOT_ORG = "root-org";
    private static final String ORG = "org";
    private final String root = "root";

    @Test
    void testGenerateUserApprovalCsv_success() {
        SearchCriteria criteria = new SearchCriteria();

        Map<String, Object> userInfo = Map.of(
                "email", "test@example.com",
                "firstName", "John"
        );

        WfStatusEntity wf1 = new WfStatusEntity();
        wf1.setWfId("wf123");
        wf1.setApplicationId("user123");

        Map<String, Object> item = new HashMap<>();
        item.put("userInfo", userInfo);
        item.put("wfInfo", List.of(wf1));

        List<Map<String, Object>> dataList = List.of(item);

        Map<String, Object> resultMap = new HashMap<>();
        resultMap.put("data", dataList);

        mockResponse = new Response();
        mockResponse.putAll(resultMap);

        when(workflowservice.applicationsSearch(any(), any(), any(), any())).thenReturn(mockResponse);
        ResponseEntity<ByteArrayResource> response = bpWorkFlowService.generateUserApprovalCsv(criteria);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("text/csv", response.getHeaders().getContentType().toString());
    }

    @Test
    void testGenerateUserApprovalCsv_IOException() throws Exception {
        SearchCriteria criteria = new SearchCriteria();
        BPWorkFlowServiceImpl spyService = Mockito.spy(new BPWorkFlowServiceImpl(workflowservice, cassandraOperation,
                requestServiceImpl, configuration, wfStatusRepo, accessTokenValidator, mapper, producer, contentReadService,
                userUtils, elasticsearchServiceManager));

        Map<String, Object> userInfo = Map.of("email", "test@example.com", "firstName", "John");
        WfStatusEntity wf1 = new WfStatusEntity();
        wf1.setWfId("wf123");
        wf1.setUserId("user123");

        Map<String, Object> item = new HashMap<>();
        item.put("userInfo", userInfo);
        item.put("wfInfo", List.of(wf1));

        mockResponse = new Response();
        mockResponse.put("data", List.of(item));
        when(workflowservice.applicationsSearch(any(), any(), any(), any()))
                .thenReturn(mockResponse);

        doThrow(new IOException("Simulated IO Error"))
                .when(spyService)
                .writeApprovalDataToCsv(any(), any());
        ResponseEntity<ByteArrayResource> response = spyService.generateUserApprovalCsv(criteria);
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertTrue(new String(response.getBody().getByteArray()).contains("Error generating CSV file"));
    }

    @Test
    void testLoadApprovalDataFromCsv_success() throws Exception {
        String csvContent =
                "email,userName,wfId,userId,action(approve/reject)\n" +
                        "dev.agri.user124@yopmail.com,Dev Agri Usertwentyfour,fe1d0b01-f414-4867-baea-e9a6851a71a1,e2696f18-d805-4c1d-81ed-1501b030c20e,approve";

        MockMultipartFile file = new MockMultipartFile(
                "file", "approval_data.csv", "text/csv", csvContent.getBytes(StandardCharsets.UTF_8));

        WfStatusEntity mockEntity = new WfStatusEntity();
        mockEntity.setWfId(wfId);

        when(wfStatusRepo.findByWfId(any())).thenReturn(mockEntity);
        ResponseEntity<?> response = bpWorkFlowService.loadApprovalDataFromCsv(file, "do_114296977636638720114");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(wfStatusRepo).findByWfId(any());
    }

    @Test
    void testLoadApprovalDataFromCsv_InvalidFileFormat() throws IOException {
        MultipartFile mockFile = new MockMultipartFile("file", "file.txt", "text/plain", "test".getBytes());
        ResponseEntity<?> response = bpWorkFlowService.loadApprovalDataFromCsv(mockFile, "content123");

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        SBApiResponse body = (SBApiResponse) response.getBody();
        assertNotNull(body);
        assertEquals("FAILED", body.getParams().getStatus());
        assertTrue(body.getParams().getErrmsg().contains("Invalid file format"));
    }

    @Test
    void testLoadApprovalDataFromCsv_WithValidationErrors_WithoutMockingPrivate() throws IOException {
        String invalidCsv = "email,firstName,wfId\nemail@example.com,John,\n";
        MultipartFile mockFile = new MockMultipartFile("file", "data.csv", "text/csv", invalidCsv.getBytes());

        ResponseEntity<?> response = bpWorkFlowService.loadApprovalDataFromCsv(mockFile, "content123");

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        SBApiResponse body = (SBApiResponse) response.getBody();
        assertNotNull(body);
        assertEquals("FAILED", body.getParams().getStatus());
        assertTrue(body.getResult().containsKey("validationErrors"));
    }

    @Test
    void testLoadApprovalDataFromCsv_IOExceptionHandled() throws IOException {
        MultipartFile file = mock(MultipartFile.class);
        when(file.getOriginalFilename()).thenReturn("data.csv");
        when(file.getInputStream()).thenThrow(new IOException("Simulated read error"));

        ResponseEntity<?> response = bpWorkFlowService.loadApprovalDataFromCsv(file, "content123");

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        SBApiResponse body = (SBApiResponse) response.getBody();
        assertEquals("FAILED", body.getParams().getStatus());
    }

    @Test
    void testLoadApprovalDataFromCsv_missingWorkflow_recordedAndSkipped() throws Exception {
        String csvContent =
                "email,userName,wfId,userId,action(approve/reject)\n" +
                        "missing.user@yopmail.com,Missing User,missing-wf-id,user-missing,approve";

        MockMultipartFile file = new MockMultipartFile(
                "file", "approval_data.csv", "text/csv", csvContent.getBytes(StandardCharsets.UTF_8));

        when(wfStatusRepo.findByWfId("missing-wf-id")).thenReturn(null);

        ResponseEntity<?> response = bpWorkFlowService.loadApprovalDataFromCsv(file, "content123");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(wfStatusRepo).findByWfId("missing-wf-id");
    }

    @Test
    void testLoadApprovalDataFromCsv_rowProcessedSuccessfully_mdoApprovalRole() throws Exception {
        String csvContent =
                "email,userName,wfId,userId,action(approve/reject)\n" +
                        "row.user@yopmail.com,Row User,wf-row-1,user-row-1,approve";

        MockMultipartFile file = new MockMultipartFile(
                "file", "approval_data.csv", "text/csv", csvContent.getBytes(StandardCharsets.UTF_8));

        WfStatusEntity wfStatus = new WfStatusEntity();
        wfStatus.setWfId("wf-row-1");
        wfStatus.setCurrentStatus(Constants.SEND_FOR_MDO_APPROVAL);
        wfStatus.setUpdateFieldValues("[]");
        when(wfStatusRepo.findByWfId("wf-row-1")).thenReturn(wfStatus);

        Response updateResp = new Response();
        updateResp.put(Constants.STATUS, "OK");
        Map<String, Object> data = new HashMap<>();
        data.put(Constants.STATUS, Constants.APPROVED_STATE);
        updateResp.put(Constants.DATA, data);
        doReturn(updateResp).when(bpWorkFlowService).updateBPWorkFlow(any(), any(), any(), any(), eq(Constants.MDO_ADMIN));

        ResponseEntity<?> response = bpWorkFlowService.loadApprovalDataFromCsv(file, "content123");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(bpWorkFlowService).updateBPWorkFlow(any(), any(), any(), eq("user-row-1"), eq(Constants.MDO_ADMIN));
    }

    @Test
    void testLoadApprovalDataFromCsv_rowProcessedSuccessfully_pcApprovalRole() throws Exception {
        String csvContent =
                "email,userName,wfId,userId,action(approve/reject)\n" +
                        "row.user2@yopmail.com,Row User Two,wf-row-2,user-row-2,reject";

        MockMultipartFile file = new MockMultipartFile(
                "file", "approval_data.csv", "text/csv", csvContent.getBytes(StandardCharsets.UTF_8));

        WfStatusEntity wfStatus = new WfStatusEntity();
        wfStatus.setWfId("wf-row-2");
        wfStatus.setCurrentStatus(Constants.SEND_FOR_PC_APPROVAL);
        wfStatus.setUpdateFieldValues("[]");
        when(wfStatusRepo.findByWfId("wf-row-2")).thenReturn(wfStatus);

        // Null result from updateBPWorkFlow exercises processRow's "invalid response" branch.
        doReturn(null).when(bpWorkFlowService).updateBPWorkFlow(any(), any(), any(), any(), eq(Constants.PROGRAM_COORDINATOR));

        ResponseEntity<?> response = bpWorkFlowService.loadApprovalDataFromCsv(file, "content123");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(bpWorkFlowService).updateBPWorkFlow(any(), any(), any(), eq("user-row-2"), eq(Constants.PROGRAM_COORDINATOR));
    }

    private WfRequest getRequest() {
        wfRequest = new WfRequest();
        wfRequest.setState("APPROVED");
        wfRequest.setApplicationId("batch123");
        wfRequest.setCourseId("courseABC");
        wfRequest.setUserId("user1");
        wfRequest.setActorUserId("actor1");
        wfRequest.setDeptName("IT");
        wfRequest.setComment("Approved");

        Map<String, Object> toValue = new HashMap<>();
        toValue.put("failed", "value");

        HashMap<String, Object> updateField = new HashMap<>();
        updateField.put(Constants.TO_VALUE, toValue);

        List<HashMap<String, Object>> updateFieldValues = new ArrayList<>();
        updateFieldValues.add(updateField);
        wfRequest.setUpdateFieldValues(updateFieldValues);
        return wfRequest;
    }

    @Test
    void enrolBPWorkFlow_success() throws Exception {
        wfRequest = getRequest();

        Map<String, Object> courseBatchDetails = new HashMap<>();
        courseBatchDetails.put(Constants.CURRENT_BATCH_SIZE, 50);
        courseBatchDetails.put(Constants.BATCH_NAME, "Batch Name");
        courseBatchDetails.put(Constants.START_DATE, new Date());

        when(wfStatusRepo.findByApplicationId(any())).thenReturn(new ArrayList<>());
        when(configuration.getBpBatchEnrolLimitBufferSize()).thenReturn(20);
        when(mapper.writeValueAsString(any())).thenReturn("updateFieldValue");
        when(configuration.getWorkflowApplicationTopic()).thenReturn("wf-topic");

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD),
                eq(Constants.TABLE_USER_ROLES),
                eq(Collections.singletonMap(Constants.USER_ID, wfRequest.getUserId())),
                eq(Arrays.asList(Constants.ROLE, Constants.USER_ID)),
                isNull()
        )).thenReturn(Collections.emptyMap());
        // Set up enrolment batch lookup response
        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES),
                eq(Constants.TABLE_ENROLMENT_BATCH_LOOKUP),
                anyMap(),
                anyList()))
                .thenReturn(List.of(Map.of("active", true)));

        // Set up user enrolment details and course batch details (no conflict)
        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES),
                eq(Constants.USER_ENROLMENTS_V2),
                anyMap(),
                anyList()))
                .thenReturn(List.of(Map.of(
                        Constants.COURSE_ID, "course1",
                        Constants.BATCH_ID, "batch1",
                        Constants.ACTIVE, true
                )));
        Map<String, Object> batchAttributesMap = new HashMap<>();
        batchAttributesMap.put(Constants.CURRENT_BATCH_SIZE, "50");

        ObjectMapper mapperNew = new ObjectMapper();
        String batchAttributesJson = mapperNew.writeValueAsString(batchAttributesMap);

        // Prepare courseBatch map
        Map<String, Object> courseBatch = new HashMap<>();
        courseBatch.put(Constants.BATCH_ATTRIBUTES, batchAttributesJson);
        courseBatch.put(Constants.ENROLMENT_END_DATE, Instant.now());
        courseBatch.put(Constants.START_DATE, Instant.now());
        courseBatch.put(Constants.NAME, "Test Batch");

        // Cassandra mock response
        List<Map<String, Object>> mockResponseMap = Collections.singletonList(courseBatch);

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES),
                eq(Constants.TABLE_COURSE_BATCH),
                anyMap(),
                anyList()
        )).thenReturn(mockResponseMap);

        Response response = bpWorkFlowService.enrolBPWorkFlow("rootOrg", "org", wfRequest);

        assertEquals(HttpStatus.OK, response.get(Constants.STATUS));
        assertEquals("Application status changed to ENROLL_IS_IN_PROGRESS", response.get(Constants.MESSAGE));
        verify(producer).push(eq("wf-topic"), any());
    }

    @Test
    void testIsCourseEligibleForOrg_true() {
        String orgId = "org-elig-1";
        String courseId = COURSE_ID;
        ReflectionTestUtils.setField(bpWorkFlowService, "orgeligibilityIndex", "org_elig_index");
        ReflectionTestUtils.setField(bpWorkFlowService, "orgeligibilityIndexType", "_doc");

        Map<String, Object> eligibility = new HashMap<>();
        eligibility.put(Constants.COURSEIDS, Arrays.asList(courseId));

        when(elasticsearchServiceManager.readEntity("org_elig_index", "_doc", orgId)).thenReturn(eligibility);

        boolean result = (boolean) ReflectionTestUtils.invokeMethod(bpWorkFlowService, "isCourseEligibleForOrg", orgId, courseId);
        assertTrue(result);
    }

    @Test
    void testIsCourseEligibleForOrg_false_when_no_entry() {
        String orgId = "org-elig-2";
        String courseId = "some-other-course";
        ReflectionTestUtils.setField(bpWorkFlowService, "orgeligibilityIndex", "org_elig_index");
        ReflectionTestUtils.setField(bpWorkFlowService, "orgeligibilityIndexType", "_doc");

        when(elasticsearchServiceManager.readEntity("org_elig_index", "_doc", orgId)).thenReturn(Collections.emptyMap());

        boolean result = (boolean) ReflectionTestUtils.invokeMethod(bpWorkFlowService, "isCourseEligibleForOrg", orgId, courseId);
        assertFalse(result);
    }

    @Test
    void enrolBPWorkFlow_shouldReturnBadRequest_ifBatchIsFull() {
        wfRequest = getRequest();
        // Empty course batch details to simulate batch full
        when(cassandraOperation.getRecordsByProperties(anyString(), anyString(), anyMap(), anyList()))
                .thenReturn(Collections.emptyList());

        Response response = bpWorkFlowService.enrolBPWorkFlow("rootOrg", "org", wfRequest);

        assertEquals(HttpStatus.BAD_REQUEST, response.get(Constants.STATUS));
    }

    @Test
    void testUpdateBPWorkFlow_batchStartDateError() {
        wfRequest = new WfRequest();
        wfRequest.setApplicationId("batch123");
        wfRequest.setCourseId("course456");
        wfRequest.setAction("ENROLL");
        wfRequest.setUserId("user-1");
        wfRequest.setAction("ACTION"); // Not in exclude states

        Map<String, Object> courseBatch = new HashMap<>();
        courseBatch.put(Constants.BATCH_ATTRIBUTES, "{\"currentBatchSize\":\"10\"}");
        courseBatch.put(Constants.START_DATE, Instant.now().minus(5, ChronoUnit.DAYS));
        courseBatch.put(Constants.NAME, "Batch A");

        when(configuration.getBpBatchFullValidationExcludeStates()).thenReturn(Collections.singletonList("NONE"));
        when(configuration.getBatchInProgressMessage()).thenReturn("Batch already started");
        when(cassandraOperation.getRecordsByProperties(
                anyString(), anyString(), anyMap(), anyList()
        )).thenReturn(List.of(courseBatch));

        Response response = bpWorkFlowService.updateBPWorkFlow("root", "org", wfRequest, "userId", "role");

        assertEquals(HttpStatus.BAD_REQUEST, response.get(Constants.STATUS));
        assertEquals("Batch already started", response.get(Constants.ERROR_MESSAGE));
    }

    @Test
    void testUpdateBPWorkFlowBatchSizeError() {
        wfRequest = new WfRequest();
        wfRequest.setApplicationId("batch123");
        wfRequest.setCourseId("course456");
        wfRequest.setAction("ENROLL");
        wfRequest.setUserId("user-1");
        wfRequest.setAction("ACTION"); // Not in exclude states

        Map<String, Object> courseBatch = new HashMap<>();
        courseBatch.put(Constants.BATCH_ATTRIBUTES, "{\"currentBatch\":\"10\"}");
        courseBatch.put(Constants.START_DATE, Instant.now().plus(1, ChronoUnit.DAYS));
        courseBatch.put(Constants.NAME, "Batch A");

        when(configuration.getBpBatchFullValidationExcludeStates()).thenReturn(Collections.singletonList("NONE"));
        when(cassandraOperation.getRecordsByProperties(
                anyString(), anyString(), anyMap(), anyList()
        )).thenReturn(List.of(courseBatch));

        Response response = bpWorkFlowService.updateBPWorkFlow("root", "org", wfRequest, "userId", "role");

        assertEquals(HttpStatus.BAD_REQUEST, response.get(Constants.STATUS));
    }

    @Test
    void testUpdateBPWorkFlow_batchSizeError() {
        wfRequest = new WfRequest();
        wfRequest.setApplicationId("batch123");
        wfRequest.setCourseId("course456");
        wfRequest.setAction("ENROLL");
        wfRequest.setUserId("user-1");
        wfRequest.setAction("ACTION"); // Not in exclude states

        Map<String, Object> courseBatch = new HashMap<>();
        courseBatch.put(Constants.BATCH_ATTRIBUTES, "{\"currentBatchSize\":\"1\"}");
        courseBatch.put(Constants.START_DATE, Instant.now().plus(5, ChronoUnit.DAYS));
        courseBatch.put(Constants.NAME, "Batch A");

        when(configuration.getBpBatchFullValidationExcludeStates()).thenReturn(Collections.singletonList("NONE"));
        when(cassandraOperation.getRecordsByProperties(
                anyString(), anyString(), anyMap(), anyList()
        )).thenReturn(List.of(courseBatch));

        // simulate totalApprovedUserCount = 1
        Method getTotalApprovedUserCount = ReflectionUtils.findMethod(BPWorkFlowServiceImpl.class, "getTotalApprovedUserCount", WfRequest.class);
        if (getTotalApprovedUserCount != null) {
            getTotalApprovedUserCount.setAccessible(true);
        }

        Response response = bpWorkFlowService.updateBPWorkFlow("root", "org", wfRequest, "userId", "role");

        assertNull(response);
    }

    @Test
    void testUpdateBPWorkFlow_success() {
        wfRequest = new WfRequest();
        wfRequest.setApplicationId("batch123");
        wfRequest.setCourseId("course456");
        wfRequest.setAction("ENROLL");
        wfRequest.setUserId("user-1");
        wfRequest.setAction("SKIP_VALIDATION"); // Will be excluded

        Map<String, Object> courseBatch = new HashMap<>();
        courseBatch.put(Constants.BATCH_ATTRIBUTES, "{\"currentBatchSize\":\"10\"}");
        courseBatch.put(Constants.START_DATE, Instant.now().plus(1, ChronoUnit.DAYS));
        courseBatch.put(Constants.NAME, "Batch A");

        when(configuration.getBpBatchFullValidationExcludeStates()).thenReturn(Collections.singletonList("SKIP_VALIDATION"));
        when(cassandraOperation.getRecordsByProperties(anyString(), anyString(), anyMap(), anyList()))
                .thenReturn(List.of(courseBatch));

        Response expected = new Response();
        expected.put("result", "success");

        when(workflowservice.workflowTransition(any(), any(), any(), any(), any()))
                .thenReturn(expected);

        Response response = bpWorkFlowService.updateBPWorkFlow("root", "org", wfRequest, "userId", "role");

        assertEquals("success", response.get("result"));
    }


    @Test
    void testReadBPWFApplication() {

        mockResponse = new Response();
        mockResponse.put("status", "success");
        when(workflowservice.getWfApplication(rootOrg, org, wfId, applicationId)).thenReturn(mockResponse);

        Response result = bpWorkFlowService.readBPWFApplication(rootOrg, org, wfId, applicationId);

        assertNotNull(result);
        assertEquals("success", result.get("status"));
        verify(workflowservice).getWfApplication(rootOrg, org, wfId, applicationId);
    }

    @Test
    void testBlendedProgramSearch() {
        SearchCriteria criteria = new SearchCriteria();

        mockResponse = new Response();
        mockResponse.put("status", "success");
        when(workflowservice.applicationsSearch(rootOrg, org, criteria, Constants.BLENDED_PROGRAM_SEARCH_ENABLED))
                .thenReturn(mockResponse);

        Response result = bpWorkFlowService.blendedProgramSearch(rootOrg, org, criteria);

        assertNotNull(result);
        assertEquals("success", result.get("status"));
    }

    @Test
    void testBpPCSearch() {
        SearchCriteriaV2 criteria = new SearchCriteriaV2();

        mockResponse = new Response();
        mockResponse.put("status", "success");
        when(workflowservice.appsPCSearchV2(rootOrg, org, criteria)).thenReturn(mockResponse);

        Response result = bpWorkFlowService.bpPCSearch(rootOrg, org, criteria);

        assertNotNull(result);
        assertEquals("success", result.get("status"));
        verify(workflowservice).appsPCSearchV2(rootOrg, org, criteria);
    }

    @Test
    void testBpMDOSearch() {
        SearchCriteriaV2 criteria = new SearchCriteriaV2();

        mockResponse = new Response();
        mockResponse.put("status", "success");
        when(workflowservice.appsPCSearchV2(rootOrg, org, criteria)).thenReturn(mockResponse);

        Response result = bpWorkFlowService.bpMDOSearch(rootOrg, org, criteria);

        assertNotNull(result);
        assertEquals("success", result.get("status"));
        verify(workflowservice).appsPCSearchV2(rootOrg, org, criteria);
    }

    @Test
    void testBlendedProgramStatusCount() {
        SearchCriteria criteria = new SearchCriteria();

        mockResponse = new Response();
        mockResponse.put("status", "success");
        when(workflowservice.statusCountOnApplicationId(criteria)).thenReturn(mockResponse);

        Response result = bpWorkFlowService.blendedProgramStatusCount(criteria);

        assertNotNull(result);
        assertEquals("success", result.get("status"));
        verify(workflowservice).statusCountOnApplicationId(criteria);
    }

    @Test
    void testUpdateEnrolmentDetails_enrolSuccess() {
        wfRequest = new WfRequest();
        wfRequest.setApplicationId("batch123");
        wfRequest.setCourseId("course456");
        wfRequest.setUserId("user789");
        wfRequest.setServiceName(Constants.BLENDED_PROGRAM_SERVICE_NAME);
        wfRequest.setState(Constants.SEND_FOR_PC_APPROVAL);
        wfRequest.setCreatedOn(String.valueOf(new Date()));
        // Mock batch attributes
        Map<String, Object> batchDetails = new HashMap<>();
        batchDetails.put(Constants.BATCH_ATTRIBUTES, "{\"currentBatchSize\":\"10\"}");
        batchDetails.put(Constants.ENROLMENT_END_DATE, Instant.now());
        batchDetails.put(Constants.START_DATE, Instant.now());
        batchDetails.put(Constants.NAME, "Batch Name");

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES),
                eq(Constants.TABLE_COURSE_BATCH),
                anyMap(),
                anyList())).thenReturn(Collections.singletonList(batchDetails));

        when(configuration.getCourseServiceHost()).thenReturn("http://localhost/");
        when(configuration.getAdminBlendedProgramEnrolEndPoint()).thenReturn("enrol/blended");

        Map<String, Object> enrolResp = new HashMap<>();
        enrolResp.put(Constants.RESPONSE_CODE, "OK");

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES),
                eq(Constants.TABLE_ENROLMENT_BATCH_LOOKUP),
                anyMap(),
                anyList())).thenReturn(List.of(Map.of("active", true)));

        when(requestServiceImpl.fetchResultUsingPost(any(), any(), eq(Map.class), any(HashMap.class)))
                .thenReturn(enrolResp);

        bpWorkFlowService.updateEnrolmentDetails(wfRequest);

        // No exception means success
        verify(requestServiceImpl, times(1)).fetchResultUsingPost(any(), any(), eq(Map.class), any(HashMap.class));
    }

    @Test
    void testUpdateEnrolmentDetails_enrolFails_responseNotOk() {
        wfRequest = new WfRequest();
        wfRequest.setApplicationId("batch123");
        wfRequest.setCourseId("course456");
        wfRequest.setUserId("user789");
        wfRequest.setServiceName(Constants.BLENDED_PROGRAM_SERVICE_NAME);
        wfRequest.setState(Constants.SEND_FOR_PC_APPROVAL);
        wfRequest.setCreatedOn(String.valueOf(new Date()));
        // Setup mocks same as above but with failed response
        Map<String, Object> batchDetails = new HashMap<>();
        batchDetails.put(Constants.BATCH_ATTRIBUTES, "{\"currentBatchSize\":\"10\"}");
        batchDetails.put(Constants.ENROLMENT_END_DATE, Instant.now());
        batchDetails.put(Constants.START_DATE, Instant.now());
        batchDetails.put(Constants.NAME, "Batch Name");

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES),
                eq(Constants.TABLE_COURSE_BATCH),
                anyMap(),
                anyList())).thenReturn(Collections.singletonList(batchDetails));

        when(configuration.getCourseServiceHost()).thenReturn("http://localhost/");
        when(configuration.getAdminBlendedProgramEnrolEndPoint()).thenReturn("enrol/blended");

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES),
                eq(Constants.TABLE_ENROLMENT_BATCH_LOOKUP),
                anyMap(),
                anyList())).thenReturn(List.of(Map.of("active", true)));

        Map<String, Object> enrolResp = new HashMap<>();
        enrolResp.put(Constants.RESPONSE_CODE, "ERROR");
        enrolResp.put(Constants.PARAMS, Map.of(Constants.ERROR_MESSAGE, "Enroll failed"));

        when(requestServiceImpl.fetchResultUsingPost(any(), any(), eq(Map.class), any(HashMap.class)))
                .thenReturn(enrolResp);
        when(wfStatusRepo.findByApplicationIdAndWfId(any(), any())).thenReturn(new WfStatusEntity());

        bpWorkFlowService.updateEnrolmentDetails(wfRequest);

        verify(requestServiceImpl).fetchResultUsingPost(any(), any(), eq(Map.class), any(HashMap.class));
    }

    @Test
    void testUpdateEnrolmentDetails_enrolThrowsException() {
        wfRequest = new WfRequest();
        wfRequest.setApplicationId("batch123");
        wfRequest.setCourseId("course456");
        wfRequest.setUserId("user789");
        wfRequest.setServiceName(Constants.BLENDED_PROGRAM_SERVICE_NAME);
        wfRequest.setState(Constants.SEND_FOR_PC_APPROVAL);
        wfRequest.setCreatedOn(String.valueOf(new Date()));
        // Setup valid batch
        Map<String, Object> batchDetails = new HashMap<>();
        batchDetails.put(Constants.BATCH_ATTRIBUTES, "{\"currentBatchSize\":\"10\"}");
        batchDetails.put(Constants.ENROLMENT_END_DATE, Instant.now());
        batchDetails.put(Constants.START_DATE, Instant.now());
        batchDetails.put(Constants.NAME, "Batch Name");

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES),
                eq(Constants.TABLE_COURSE_BATCH),
                anyMap(),
                anyList())).thenReturn(Collections.singletonList(batchDetails));

        when(configuration.getCourseServiceHost()).thenReturn("http://localhost/");
        when(configuration.getAdminBlendedProgramEnrolEndPoint()).thenReturn("enrol/blended");

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES),
                eq(Constants.TABLE_ENROLMENT_BATCH_LOOKUP),
                anyMap(),
                anyList())).thenReturn(List.of(Map.of("active", true)));

        when(requestServiceImpl.fetchResultUsingPost(any(), any(), eq(Map.class), any(HashMap.class)))
                .thenThrow(new RuntimeException("Simulated exception"));
        when(wfStatusRepo.findByApplicationIdAndWfId(any(), any())).thenReturn(new WfStatusEntity());

        bpWorkFlowService.updateEnrolmentDetails(wfRequest);

        verify(requestServiceImpl).fetchResultUsingPost(any(), any(), eq(Map.class), any(HashMap.class));
    }

    @Test
    void testUpdateEnrolmentDetails_enrolNotAllowed_dueToBatchSize() {
        wfRequest = new WfRequest();
        wfRequest.setApplicationId("batch123");
        wfRequest.setCourseId("course456");
        wfRequest.setUserId("user789");
        wfRequest.setServiceName(Constants.BLENDED_PROGRAM_SERVICE_NAME);
        wfRequest.setState(Constants.SEND_FOR_PC_APPROVAL);
        wfRequest.setCreatedOn(String.valueOf(new Date()));
        // Simulate batch full
        Map<String, Object> batchDetails = new HashMap<>();
        batchDetails.put(Constants.BATCH_ATTRIBUTES, "{\"currentBatchSize\":\"1\"}");
        batchDetails.put(Constants.ENROLMENT_END_DATE, Instant.now());
        batchDetails.put(Constants.START_DATE, Instant.now());
        batchDetails.put(Constants.NAME, "Batch Name");

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES),
                eq(Constants.TABLE_COURSE_BATCH),
                anyMap(),
                anyList())).thenReturn(Collections.singletonList(batchDetails));

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES),
                eq(Constants.TABLE_ENROLMENT_BATCH_LOOKUP),
                anyMap(),
                anyList())).thenReturn(List.of(
                Map.of("active", true), Map.of("active", true) // 2 users > batch size 1
        ));

        bpWorkFlowService.updateEnrolmentDetails(wfRequest);

        verify(requestServiceImpl, never()).fetchResultUsingPost(any(), any(), eq(Map.class), any(HashMap.class));
    }

    @Test
    void testUpdateEnrolmentDetails_nonBlendedServiceName_usesDefaultEndpointAndSkipsReverseOnFailure() {
        // state matches SEND_FOR_PC_APPROVAL but serviceName does NOT match BLENDED_PROGRAM_SERVICE_NAME,
        // so isPcApprovalForBlendedProgram() is false even though the state half of its "&&" is true -
        // every other updateEnrolmentDetails test in this class uses the blended-program combo, so this
        // covers appendEnrolEndpoint's getAdminEnrolEndPoint() else-branch and confirms
        // reverseIfPcApprovalForBlendedProgram correctly skips reverseApprovedRequest on failure.
        wfRequest = new WfRequest();
        wfRequest.setApplicationId("batch123");
        wfRequest.setCourseId("course456");
        wfRequest.setUserId("user789");
        wfRequest.setServiceName("SOME_OTHER_SERVICE");
        wfRequest.setState(Constants.SEND_FOR_PC_APPROVAL);
        wfRequest.setWfId("wf-non-blended");
        wfRequest.setCreatedOn(String.valueOf(new Date()));

        Map<String, Object> batchDetails = new HashMap<>();
        batchDetails.put(Constants.BATCH_ATTRIBUTES, "{\"currentBatchSize\":\"10\"}");
        batchDetails.put(Constants.ENROLMENT_END_DATE, Instant.now());
        batchDetails.put(Constants.START_DATE, Instant.now());
        batchDetails.put(Constants.NAME, "Batch Name");

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES), eq(Constants.TABLE_COURSE_BATCH), anyMap(), anyList()))
                .thenReturn(Collections.singletonList(batchDetails));
        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES), eq(Constants.TABLE_ENROLMENT_BATCH_LOOKUP), anyMap(), anyList()))
                .thenReturn(List.of(Map.of("active", true)));

        when(configuration.getCourseServiceHost()).thenReturn("http://localhost/");
        when(configuration.getAdminEnrolEndPoint()).thenReturn("enrol/default");

        Map<String, Object> enrolResp = new HashMap<>();
        enrolResp.put(Constants.RESPONSE_CODE, "ERROR");
        enrolResp.put(Constants.PARAMS, Map.of(Constants.ERROR_MESSAGE, "Enroll failed"));
        when(requestServiceImpl.fetchResultUsingPost(any(), any(), eq(Map.class), any(HashMap.class)))
                .thenReturn(enrolResp);

        bpWorkFlowService.updateEnrolmentDetails(wfRequest);

        verify(requestServiceImpl).fetchResultUsingPost(any(), any(), eq(Map.class), any(HashMap.class));
        // Not a PC-approval-for-blended-program request, so reverseApprovedRequest must never run.
        verify(wfStatusRepo, never()).findByApplicationIdAndWfId(any(), any());
    }

    @Test
    void testUpdateEnrolmentDetails_nonPcApprovalState_usesDefaultEnrolEndpoint() {
        // state does NOT match SEND_FOR_PC_APPROVAL at all, covering isPcApprovalForBlendedProgram's
        // first (state) condition's false outcome directly (every other test in this class leaves it true).
        wfRequest = new WfRequest();
        wfRequest.setApplicationId("batch123");
        wfRequest.setCourseId("course456");
        wfRequest.setUserId("user789");
        wfRequest.setServiceName(Constants.BLENDED_PROGRAM_SERVICE_NAME);
        wfRequest.setState(Constants.SEND_FOR_MDO_APPROVAL);
        wfRequest.setCreatedOn(String.valueOf(new Date()));

        Map<String, Object> batchDetails = new HashMap<>();
        batchDetails.put(Constants.BATCH_ATTRIBUTES, "{\"currentBatchSize\":\"10\"}");
        batchDetails.put(Constants.ENROLMENT_END_DATE, Instant.now());
        batchDetails.put(Constants.START_DATE, Instant.now());
        batchDetails.put(Constants.NAME, "Batch Name");

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES), eq(Constants.TABLE_COURSE_BATCH), anyMap(), anyList()))
                .thenReturn(Collections.singletonList(batchDetails));
        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES), eq(Constants.TABLE_ENROLMENT_BATCH_LOOKUP), anyMap(), anyList()))
                .thenReturn(List.of(Map.of("active", true)));

        when(configuration.getCourseServiceHost()).thenReturn("http://localhost/");
        when(configuration.getAdminEnrolEndPoint()).thenReturn("enrol/default");

        Map<String, Object> enrolResp = new HashMap<>();
        enrolResp.put(Constants.RESPONSE_CODE, "OK");
        when(requestServiceImpl.fetchResultUsingPost(any(), any(), eq(Map.class), any(HashMap.class)))
                .thenReturn(enrolResp);

        bpWorkFlowService.updateEnrolmentDetails(wfRequest);

        verify(requestServiceImpl).fetchResultUsingPost(any(), any(), eq(Map.class), any(HashMap.class));
        verify(wfStatusRepo, never()).findByApplicationIdAndWfId(any(), any());
    }

    @Test
    void testBlendedProgramUserSearch() {
        String userId = "user1";
        SearchCriteria criteria = new SearchCriteria();
        mockResponse = new Response();

        when(workflowservice.applicationsSearch(eq(rootOrg), eq(org), any(SearchCriteria.class)))
                .thenReturn(mockResponse);

        Response response = bpWorkFlowService.blendedProgramUserSearch(rootOrg, org, userId, criteria);

        assertEquals(mockResponse, response);
        assertEquals(userId, criteria.getUserId());
        verify(workflowservice).applicationsSearch(eq(rootOrg), eq(org), any(SearchCriteria.class));
    }

    @Test
    void testReadBPWFApplication_whenApplicationExists_andIsPCFalse() {
        boolean isPc = false;

        WfStatusEntity entity = new WfStatusEntity();
        entity.setWfId(wfId);

        when(wfStatusRepo.findByWfId(wfId)).thenReturn(entity);

        Response response = bpWorkFlowService.readBPWFApplication(wfId, isPc);

        assertEquals(Constants.SUCCESSFUL, response.get(Constants.MESSAGE));
        assertEquals(HttpStatus.OK, response.get(Constants.STATUS));
        List<?> dataList = (List<?>) response.get(Constants.DATA);
        assertEquals(1, dataList.size());
    }

    @Test
    void testReadBPWFApplication_whenNoApplication() {
        when(wfStatusRepo.findByWfId(anyString())).thenReturn(null);

        Response response = bpWorkFlowService.readBPWFApplication("random", true);

        assertEquals(Constants.SUCCESSFUL, response.get(Constants.MESSAGE));
        assertEquals(HttpStatus.OK, response.get(Constants.STATUS));
        List<?> dataList = (List<?>) response.get(Constants.DATA);
        assertTrue(dataList.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            Constants.APPROVED,
            Constants.REMOVED,
            "UNKNOWN"
    })
    void testProcessWFRequest_byStatus(String status) {
        wfRequest = new WfRequest();
        wfRequest.setWfId("wf1");

        WfStatusEntity wfStatusEntity = new WfStatusEntity();
        wfStatusEntity.setCurrentStatus(status);

        when(wfStatusRepo.findByWfId("wf1")).thenReturn(wfStatusEntity);

        bpWorkFlowService.processWFRequest(wfRequest);

        verify(wfStatusRepo).findByWfId("wf1");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            Constants.ENROLL_IS_IN_PROGRESS,
            Constants.ONE_STEP_MDO_APPROVAL,
            Constants.ADMIN_ENROLL_IS_IN_PROGRESS
    })
    void testProcessWFRequest_1_byStatus(String status) {
        wfRequest = new WfRequest();
        wfRequest.setWfId("wf1");

        WfStatusEntity wfStatusEntity = new WfStatusEntity();
        wfStatusEntity.setCurrentStatus(status);

        when(wfStatusRepo.findByWfId("wf1")).thenReturn(wfStatusEntity);

        ApplicationException exception = assertThrows(
                ApplicationException.class,
                () -> bpWorkFlowService.processWFRequest(wfRequest),
                "Expected processWFRequest to throw, but it didn't"
        );
        assertTrue(exception.getMessage().contains("Workflow parsing error occurred!"));
    }

    @Test
    void testRemoveEnrolmentDetails_successful() {
        wfRequest = new WfRequest();
        wfRequest.setApplicationId("batch1");
        wfRequest.setCourseId("course1");
        wfRequest.setUserId("user1");

        // Mock config
        when(configuration.getCourseServiceHost()).thenReturn("http://course-host/");
        when(configuration.getAdminUnEnrolEndPoint()).thenReturn("unenroll");

        // Mock requestServiceImpl
        Map<String, Object> enrolResp = new HashMap<>();
        enrolResp.put(Constants.RESPONSE_CODE, "OK");

        when(requestServiceImpl.fetchResultUsingPost(any(StringBuilder.class), any(), eq(Map.class), any(HashMap.class)))
                .thenReturn(enrolResp);

        assertDoesNotThrow(()-> bpWorkFlowService.removeEnrolmentDetails(wfRequest));

    }

    @Test
    void testRemoveEnrolmentDetails_failureResponse() {
        wfRequest = new WfRequest();
        wfRequest.setApplicationId("batch1");
        wfRequest.setCourseId("course1");
        wfRequest.setUserId("user1");

        when(configuration.getCourseServiceHost()).thenReturn("http://localhost/");
        when(configuration.getAdminUnEnrolEndPoint()).thenReturn("/unenroll");

        Map<String, Object> param = new HashMap<>();
        param.put(Constants.ERROR_MESSAGE, "Something went wrong");

        Map<String, Object> failResp = new HashMap<>();
        failResp.put(Constants.RESPONSE_CODE, "FAIL");
        failResp.put(Constants.PARAMS, param);

        when(requestServiceImpl.fetchResultUsingPost(any(StringBuilder.class), any(), eq(Map.class), any(HashMap.class)))
                .thenReturn(failResp);

        assertDoesNotThrow(()-> bpWorkFlowService.removeEnrolmentDetails(wfRequest));
    }

    @Test
    void testRemoveEnrolmentDetails_exception() {
        wfRequest = new WfRequest();
        wfRequest.setApplicationId("batch1");
        wfRequest.setCourseId("course1");
        wfRequest.setUserId("user1");

        when(configuration.getCourseServiceHost()).thenReturn("http://localhost/");
        when(configuration.getAdminUnEnrolEndPoint()).thenReturn("/unenroll");

        when(requestServiceImpl.fetchResultUsingPost(any(StringBuilder.class), any(), eq(Map.class), any(HashMap.class)))
                .thenThrow(new RuntimeException("Failure"));

        assertDoesNotThrow(()->bpWorkFlowService.removeEnrolmentDetails(wfRequest));
    }

    @Test
    void testReadStats_invalidRequest_emptyRequestBody() {
        Map<String, Object> input = Map.of(Constants.REQUEST, "");

        Response response = bpWorkFlowService.readStats(input);
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getResponseCode());
    }

    @Test
    void testReadStats_invalidRequest_nullRequestBody_returnsBadRequest() {
        Map<String, Object> input = new HashMap<>();
        input.put(Constants.REQUEST, null);

        Response response = bpWorkFlowService.readStats(input);

        assertEquals(Constants.FAILED, response.get(Constants.MESSAGE));
        assertEquals("Invalid Request", response.get(Constants.ERROR_MESSAGE));
        assertEquals(HttpStatus.BAD_REQUEST, response.get(Constants.STATUS));
        assertEquals(HttpStatus.BAD_REQUEST, response.getResponseCode());
    }

    @Test
    void testReadStats_invalidRequest_emptyCourseIdList() {
        Map<String, Object> requestBody = Map.of(Constants.COURSE_ID_LIST, Collections.emptyList());
        Map<String, Object> input = Map.of(Constants.REQUEST, requestBody);

        Response response = bpWorkFlowService.readStats(input);

        assertEquals(Constants.FAILED, response.get(Constants.MESSAGE));
        assertEquals("Invalid Request. CourseIdList is empty.", response.get(Constants.ERROR_MESSAGE));
        assertEquals(HttpStatus.BAD_REQUEST, response.get(Constants.STATUS));
        assertEquals(HttpStatus.BAD_REQUEST, response.getResponseCode());
    }

    @Test
    void testReadStats_validRequest_withActiveBatch() {
        Map<String, Object> requestBody = Map.of(Constants.COURSE_ID_LIST, List.of(COURSE_ID));
        Map<String, Object> input = Map.of(Constants.REQUEST, requestBody);

        // Mock Cassandra batch record with future end date
        Instant futureDate = Instant.now().plusSeconds(86400);
        Map<String, Object> courseBatch = new HashMap<>();
        courseBatch.put(Constants.END_DATE, futureDate);
        courseBatch.put(Constants.COURSE_ID_KEY, COURSE_ID);
        courseBatch.put(Constants.BATCH_ID_KEY, BATCH_ID);

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES),
                eq(Constants.TABLE_COURSE_BATCH),
                anyMap(),
                anyList()
        )).thenReturn(List.of(courseBatch));

        // Mock WfStatusEntity entries
        WfStatusEntity approved = new WfStatusEntity();
        approved.setCurrentStatus(Constants.APPROVED);

        WfStatusEntity rejected = new WfStatusEntity();
        rejected.setCurrentStatus(Constants.REJECTED);

        WfStatusEntity newReq = new WfStatusEntity();
        newReq.setCurrentStatus(Constants.SEND_FOR_PC_APPROVAL);

        when(wfStatusRepo.findByServiceNameAndApplicationId(
                Constants.BLENDED_PROGRAM_SERVICE_NAME, BATCH_ID))
                .thenReturn(List.of(approved, rejected, newReq));

        Response response = bpWorkFlowService.readStats(input);

        assertEquals(HttpStatus.OK, response.getResponseCode());
        assertEquals(1, response.getResult().get(Constants.COUNT));
        assertNotNull(response.getResult().get(Constants.CONTENT));
    }

    @Test
    void testReadStats_unrecognizedWfStatus_hitsDefaultSwitchBranch() {
        // tallyBlendedProgramStatusCounts' switch only has its SEND_FOR_PC_APPROVAL/REJECTED/APPROVED
        // cases exercised elsewhere in this class; nothing exercises its "default: break;" case, so
        // feed it a status string that matches none of the named cases.
        Map<String, Object> requestBody = Map.of(Constants.COURSE_ID_LIST, List.of(COURSE_ID));
        Map<String, Object> input = Map.of(Constants.REQUEST, requestBody);

        Instant futureDate = Instant.now().plusSeconds(86400);
        Map<String, Object> courseBatch = new HashMap<>();
        courseBatch.put(Constants.END_DATE, futureDate);
        courseBatch.put(Constants.COURSE_ID_KEY, COURSE_ID);
        courseBatch.put(Constants.BATCH_ID_KEY, BATCH_ID);

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES), eq(Constants.TABLE_COURSE_BATCH), anyMap(), anyList()
        )).thenReturn(List.of(courseBatch));

        WfStatusEntity unknownStatus = new WfStatusEntity();
        unknownStatus.setCurrentStatus("SOME_UNRECOGNIZED_STATUS");

        when(wfStatusRepo.findByServiceNameAndApplicationId(
                Constants.BLENDED_PROGRAM_SERVICE_NAME, BATCH_ID))
                .thenReturn(List.of(unknownStatus));

        Response response = bpWorkFlowService.readStats(input);

        assertEquals(HttpStatus.OK, response.getResponseCode());
        Map<String, Object> courseStats = (Map<String, Object>) ((Collection<?>) response.getResult().get(Constants.CONTENT))
                .iterator().next();
        Map<?, ?> respBatchDetailsMap = (Map<?, ?>) courseStats.get(Constants.BATCH_DETAILS_KEY);
        Map<?, ?> batchDetail = (Map<?, ?>) respBatchDetailsMap.values().iterator().next();
        assertEquals(0L, batchDetail.get(Constants.NEW_REQUEST_COUNT));
        assertEquals(0L, batchDetail.get(Constants.LEARNER_COUNT));
        assertEquals(0L, batchDetail.get(Constants.REJECTED_COUNT));
    }

    @Test
    void testReadStats_validRequest_withExpiredBatch() {
        Map<String, Object> requestBody = Map.of(Constants.COURSE_ID_LIST, List.of(COURSE_ID));
        Map<String, Object> input = Map.of(Constants.REQUEST, requestBody);

        // Expired batch (end date before today)
        Instant pastDate = Instant.now().minusSeconds(86400);
        Map<String, Object> expiredBatch = new HashMap<>();
        expiredBatch.put(Constants.END_DATE, pastDate);
        expiredBatch.put(Constants.COURSE_ID_KEY, COURSE_ID);
        expiredBatch.put(Constants.BATCH_ID_KEY, BATCH_ID);

        when(cassandraOperation.getRecordsByProperties(
                any(), any(), anyMap(), anyList()
        )).thenReturn(List.of(expiredBatch));

        Response response = bpWorkFlowService.readStats(input);

        assertEquals(HttpStatus.OK, response.getResponseCode());
        assertEquals(0, response.getResult().get(Constants.COUNT));
    }

    @Test
    void testReadStats_batchMissingEndDate_currentBehaviorThrowsAndIsCaught() {
        Map<String, Object> requestBody = Map.of(Constants.COURSE_ID_LIST, List.of(COURSE_ID));
        Map<String, Object> input = Map.of(Constants.REQUEST, requestBody);

        // No END_DATE key present -> endDate resolves to null, and the current implementation
        // calls todayDate.after(null), which throws NullPointerException. This is caught by
        // readStats' own outer try/catch, documenting current (buggy) behavior rather than fixing it.
        Map<String, Object> courseBatch = new HashMap<>();
        courseBatch.put(Constants.COURSE_ID_KEY, COURSE_ID);
        courseBatch.put(Constants.BATCH_ID_KEY, BATCH_ID);

        when(cassandraOperation.getRecordsByProperties(any(), any(), anyMap(), anyList()))
                .thenReturn(List.of(courseBatch));

        Response response = bpWorkFlowService.readStats(input);

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getResponseCode());
    }

    @Test
    void testReadStats_sameCourseIdTwice_mergesIntoSingleCourseBatchEntry() {
        Map<String, Object> requestBody = Map.of(Constants.COURSE_ID_LIST, List.of(COURSE_ID));
        Map<String, Object> input = Map.of(Constants.REQUEST, requestBody);

        Instant futureDate = Instant.now().plusSeconds(86400);
        Map<String, Object> batchOne = new HashMap<>();
        batchOne.put(Constants.END_DATE, futureDate);
        batchOne.put(Constants.COURSE_ID_KEY, COURSE_ID);
        batchOne.put(Constants.BATCH_ID_KEY, "batch-one");

        Map<String, Object> batchTwo = new HashMap<>();
        batchTwo.put(Constants.END_DATE, futureDate);
        batchTwo.put(Constants.COURSE_ID_KEY, COURSE_ID);
        batchTwo.put(Constants.BATCH_ID_KEY, "batch-two");

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES), eq(Constants.TABLE_COURSE_BATCH), anyMap(), anyList()))
                .thenReturn(List.of(batchOne, batchTwo));
        when(wfStatusRepo.findByServiceNameAndApplicationId(eq(Constants.BLENDED_PROGRAM_SERVICE_NAME), anyString()))
                .thenReturn(Collections.emptyList());

        Response response = bpWorkFlowService.readStats(input);

        assertEquals(HttpStatus.OK, response.getResponseCode());
        // Both batches share the same courseId, so the second pass must merge into the
        // already-created course entry rather than creating a new one.
        assertEquals(1, response.getResult().get(Constants.COUNT));
    }

    @Test
    void testReadStats_exceptionThrown() {
        Map<String, Object> requestBody = Map.of(Constants.COURSE_ID_LIST, List.of(COURSE_ID));
        Map<String, Object> input = Map.of(Constants.REQUEST, requestBody);

        when(cassandraOperation.getRecordsByProperties(any(), any(), anyMap(), anyList()))
                .thenThrow(new RuntimeException("Database error"));

        Response response = bpWorkFlowService.readStats(input);

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.get(Constants.STATUS));
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getResponseCode());
        assertTrue(((String) response.get(Constants.ERROR_MESSAGE)).contains("Failed to get the stats"));
    }

    private WfRequest getSampleRequest() {
        WfRequest req = new WfRequest();
        req.setApplicationId(BATCH_ID);
        req.setCourseId(COURSE_ID);
        req.setUserId(USER_ID);
        req.setServiceName("service");
        req.setActorUserId("actor-id");
        req.setDeptName("dept");
        req.setComment("test comment");
        req.setUpdateFieldValues(List.of(new HashMap<>()));
        return req;
    }

    @Test
    void testAdminEnrolBPWorkFlow_success() {
        WfRequest req = getSampleRequest();

        Map<String, Object> courseBatchMap = new HashMap<>();
        courseBatchMap.put(Constants.CURRENT_BATCH_SIZE, 10);
        courseBatchMap.put(Constants.START_DATE, Instant.now());
        courseBatchMap.put(Constants.ENROLMENT_END_DATE, Instant.now().plusSeconds(3600));
        courseBatchMap.put(Constants.BATCH_NAME, "Test Batch");

        // Mock course batch attributes
        Map<String, Object> batchAttr = Map.of(Constants.BATCH_ATTRIBUTES, "{\"currentBatchSize\":\"10\"}",
                Constants.START_DATE, Instant.now(), Constants.ENROLMENT_END_DATE, Instant.now().plusSeconds(3600),
                Constants.NAME, "Test Batch");
        when(cassandraOperation.getRecordsByProperties(any(), any(), anyMap(), anyList()))
                .thenReturn(List.of(batchAttr));

        when(wfStatusRepo.findByApplicationId(BATCH_ID)).thenReturn(List.of());

        when(configuration.getBpBatchEnrolLimitBufferSize()).thenReturn(20); // 20% buffer

        WfStatusEntity fullStatus = new WfStatusEntity();
        fullStatus.setCurrentStatus("APPROVED");
        when(wfStatusRepo.findByServiceNameAndUserIdAndApplicationId(any(), any(), any())).thenReturn(List.of(fullStatus));

        Response response = bpWorkFlowService.adminEnrolBPWorkFlow(ROOT_ORG, ORG, req);

        assertEquals(HttpStatus.OK, response.get(Constants.STATUS));
        assertTrue(response.get(Constants.MESSAGE).toString().contains("Not allowed to enroll the user to the Blended Program"));
    }

    @Test
    void testAdminEnrolBPWorkFlow_withNullServiceName_shouldDefault() {
        WfRequest req = getSampleRequest();

        when(cassandraOperation.getRecordsByProperties(any(), any(), anyMap(), anyList()))
                .thenReturn(List.of());

        when(configuration.getBatchFullMesg()).thenReturn("Batch full");

        Response response = bpWorkFlowService.adminEnrolBPWorkFlow(ROOT_ORG, ORG, req);

        assertEquals(HttpStatus.BAD_REQUEST, response.get(Constants.STATUS));
        assertEquals("Batch full", response.get(Constants.ERROR_MESSAGE));
    }

    @Test
    void testAdminEnrolBPWorkFlow_batchIsFull() {
        WfRequest req = getSampleRequest();

        Map<String, Object> batchAttr = Map.of(Constants.BATCH_ATTRIBUTES, "{\"currentBatchSize\":\"1\"}",
                Constants.START_DATE, Instant.now(), Constants.ENROLMENT_END_DATE, Instant.now().plusSeconds(3600),
                Constants.NAME, "Test Batch");

        when(cassandraOperation.getRecordsByProperties(any(), any(), anyMap(), anyList()))
                .thenReturn(List.of(batchAttr));


        WfStatusEntity fullStatus = new WfStatusEntity();
        fullStatus.setCurrentStatus("APPROVED");

        when(wfStatusRepo.findByApplicationId(any())).thenReturn(List.of(fullStatus));
        when(configuration.getBpBatchFullValidationExcludeStates()).thenReturn(List.of());

        when(configuration.getBatchFullMesg()).thenReturn("Batch full");

        Response response = bpWorkFlowService.adminEnrolBPWorkFlow(ROOT_ORG, ORG, req);

        assertEquals(HttpStatus.BAD_REQUEST, response.get(Constants.STATUS));
        assertEquals("Batch full", response.get(Constants.ERROR_MESSAGE));
    }

    @Test
    void testAdminEnrolBPWorkFlow_scheduleConflictExists() {
        WfRequest req = getSampleRequest();

        Map<String, Object> batchAttr = Map.of(
                Constants.BATCH_ATTRIBUTES, "{\"currentBatchSize\":\"10\"}",
                Constants.START_DATE, Instant.now(),
                Constants.ENROLMENT_END_DATE, Instant.now().plusSeconds(3600),
                Constants.NAME, "Test Batch"
        );

        when(cassandraOperation.getRecordsByProperties(any(), any(), anyMap(), anyList()))
                .thenReturn(List.of(batchAttr));

        when(wfStatusRepo.findByApplicationId(any())).thenReturn(List.of());
        when(configuration.getBpBatchEnrolLimitBufferSize()).thenReturn(0);

        doReturn(true).when(bpWorkFlowService).scheduleConflictCheck(any());

        Response response = bpWorkFlowService.adminEnrolBPWorkFlow(ROOT_ORG, ORG, req);

        assertEquals(HttpStatus.NOT_ACCEPTABLE, response.get(Constants.STATUS));
        assertTrue(response.get(Constants.MESSAGE).toString().contains("schedule conflict"));
    }


    @Test
    void testAdminEnrolBPWorkFlow_duplicateEnrollment() {
        WfRequest req = getSampleRequest();

        Map<String, Object> batchAttr = Map.of(Constants.BATCH_ATTRIBUTES, "{\"currentBatchSize\":\"10\"}",
                Constants.START_DATE, Instant.now(), Constants.ENROLMENT_END_DATE, Instant.now().plusSeconds(3600),
                Constants.NAME, "Test Batch");

        when(cassandraOperation.getRecordsByProperties(any(), any(), anyMap(), anyList()))
                .thenReturn(List.of(batchAttr));
        when(wfStatusRepo.findByApplicationId(any())).thenReturn(List.of());

        // Simulate user already enrolled
        when(wfStatusRepo.findByServiceNameAndUserIdAndApplicationId(any(), any(), any()))
                .thenReturn(List.of(new WfStatusEntity()));

        Response response = bpWorkFlowService.adminEnrolBPWorkFlow(ROOT_ORG, ORG, req);

        assertEquals(HttpStatus.OK, response.get(Constants.STATUS));
        assertTrue(response.get(Constants.MESSAGE).toString().contains("Not allowed to enroll"));
    }

    @Test
    void testAdminEnrolBPWorkFlow_success_newEnrollment() throws Exception {
        WfRequest req = getSampleRequest();
        req.setState("INITIAL");

        Map<String, Object> batchAttr = Map.of(Constants.BATCH_ATTRIBUTES, "{\"currentBatchSize\":\"10\"}",
                Constants.START_DATE, Instant.now(), Constants.ENROLMENT_END_DATE, Instant.now().plusSeconds(3600),
                Constants.NAME, "Test Batch");
        when(cassandraOperation.getRecordsByProperties(any(), any(), anyMap(), anyList()))
                .thenReturn(List.of(batchAttr));
        when(wfStatusRepo.findByApplicationId(any())).thenReturn(List.of());
        when(configuration.getBpBatchEnrolLimitBufferSize()).thenReturn(20);
        // No existing enrollment for this user -> should proceed into the "new enrollment" branch.
        when(wfStatusRepo.findByServiceNameAndUserIdAndApplicationId(any(), any(), any())).thenReturn(List.of());
        when(configuration.getWorkflowApplicationTopic()).thenReturn("wf-topic");
        when(mapper.writeValueAsString(any())).thenReturn("[]");

        Response response = bpWorkFlowService.adminEnrolBPWorkFlow(ROOT_ORG, ORG, req);

        assertEquals(HttpStatus.OK, response.get(Constants.STATUS));
        assertTrue(req.isNominatedByMdo());
        assertEquals(Constants.INITIATE, req.getAction());
        verify(producer).push(eq("wf-topic"), any());
        verify(wfStatusRepo).save(any(WfStatusEntity.class));
    }

    @Test
    void testAdminEnrolBPWorkFlow_invalidBatchAttributes_shouldReturnEmpty() {
        WfRequest req = getSampleRequest();

        // Invalid JSON in batch attributes triggers catch
        Map<String, Object> batchAttr = Map.of(Constants.BATCH_ATTRIBUTES, "invalid-json");
        when(cassandraOperation.getRecordsByProperties(any(), any(), anyMap(), anyList()))
                .thenReturn(List.of(batchAttr));

        when(configuration.getBatchFullMesg()).thenReturn("Batch full");

        Response response = bpWorkFlowService.adminEnrolBPWorkFlow(ROOT_ORG, ORG, req);

        assertEquals(HttpStatus.BAD_REQUEST, response.get(Constants.STATUS));
        assertEquals("Batch full", response.get(Constants.ERROR_MESSAGE));
    }

    @Test
    void testAdminEnrolBPWorkFlow_emptyBatchFromDB_shouldReturnEmpty() {
        WfRequest req = getSampleRequest();

        when(cassandraOperation.getRecordsByProperties(any(), any(), anyMap(), anyList()))
                .thenReturn(Collections.emptyList());

        when(configuration.getBatchFullMesg()).thenReturn("Batch full");

        Response response = bpWorkFlowService.adminEnrolBPWorkFlow(ROOT_ORG, ORG, req);

        assertEquals(HttpStatus.BAD_REQUEST, response.get(Constants.STATUS));
        assertEquals("Batch full", response.get(Constants.ERROR_MESSAGE));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "oneStepPCApproval",
            "oneStepMDOApproval",
            "twoStepMDOAndPCApproval",
            "twoStepPCAndMDOApproval"
    })
    void testGetWorkFlowConfigParameterized(String serviceName) throws Exception {
        // Mock response structure
        Map<String, Object> response = new HashMap<>();
        response.put("value", "{\"name\":\"workflowModel\"}");
        Map<String, Object> mockResponseMap = new HashMap<>();
        mockResponseMap.put("response", response);
        Map<String, Object> result = new HashMap<>();
        result.put("result", mockResponseMap);

        // Mocks
        when(requestServiceImpl.fetchResultUsingGet(any())).thenReturn(result);
        when(mapper.readValue(anyString(), eq(Map.class))).thenReturn(Map.of("name", "workflowModel"));
        when(mapper.convertValue(any(), ArgumentMatchers.<TypeReference<WorkFlowModel>>any())).thenReturn(new WorkFlowModel());

        // Execute
        WorkFlowModel wfModel = bpWorkFlowService.getWorkFlowConfig(serviceName);

        // Assert
        assertNotNull(wfModel);
    }

    @Test
    void testGetWorkFlowConfig_exceptionThrown() {
        String serviceName = "ONE_STEP_PC_APPROVAL";
        ApplicationException ex = assertThrows(ApplicationException.class, () ->
                bpWorkFlowService.getWorkFlowConfig(serviceName));

        assertTrue(ex.getMessage().contains("Workflow parsing error occurred!"));
    }

    @Test
    void testRemoveApprovedUserSuccess() throws Exception {

        String userId = "user123";
        boolean isPc = true;

        WfRequest localWfRequest = new WfRequest();
        localWfRequest.setApplicationId("app123");
        localWfRequest.setCourseId("course123");
        localWfRequest.setUserId(userId);

        WfStatusEntity entity = new WfStatusEntity();
        entity.setWfId("wf-id-01");
        entity.setCurrentStatus(Constants.APPROVED);
        entity.setUpdateFieldValues("[{\"toValue\":{\"name\":\"Test\"}}]");
        entity.setServiceName("serviceName");
        entity.setRootOrg("igot");
        entity.setDeptName("dept");
        entity.setOrg("org123");

        when(wfStatusRepo.findWorkflowByBatchAndUser("app123", userId))
                .thenReturn(List.of(entity));

        when(mapper.readValue(anyString(), any(TypeReference.class)))
                .thenReturn(List.of(Map.of("key", "value")));

        Response updateResponse = new Response();
        updateResponse.put(Constants.STATUS, HttpStatus.OK);

        doReturn(updateResponse).when(bpWorkFlowService)
                .updateBPWorkFlow("igot", "org123", localWfRequest, userId, Constants.PROGRAM_COORDINATOR);

        // Act
        Response result = bpWorkFlowService.removeApprovedUser(localWfRequest, isPc);

        // Assert
        assertEquals(HttpStatus.OK, result.get(Constants.STATUS));
    }


    @Test
    void testRemoveApprovedUser_Fails_When_ApplicationIdMissing() {
        WfRequest request = new WfRequest();
        request.setCourseId("course123");

        Response response = bpWorkFlowService.removeApprovedUser(request, true);

        assertEquals(HttpStatus.BAD_REQUEST, response.get(Constants.STATUS));
        assertEquals("applicationId must not be empty.", response.get(Constants.ERROR_MESSAGE));
    }

    @Test
    void testRemoveApprovedUser_Fails_When_UserIdMissing() {
        WfRequest request = new WfRequest();
        request.setApplicationId("app123");
        request.setCourseId("course123");

        Response response = bpWorkFlowService.removeApprovedUser(request, true);

        assertEquals(HttpStatus.BAD_REQUEST, response.get(Constants.STATUS));
        assertEquals("userId must not be empty.", response.get(Constants.ERROR_MESSAGE));
    }

    @Test
    void testRemoveApprovedUser_Fails_When_CourseIdMissing() {
        WfRequest request = new WfRequest();
        request.setApplicationId("app123");
        request.setUserId("user123");

        Response response = bpWorkFlowService.removeApprovedUser(request, true);

        assertEquals(HttpStatus.BAD_REQUEST, response.get(Constants.STATUS));
        assertEquals("courseId must not be empty.", response.get(Constants.ERROR_MESSAGE));
    }

    @Test
    void testRemoveApprovedUser_NoActiveWorkflow() {
        WfRequest request = new WfRequest();
        request.setApplicationId("app123");
        request.setCourseId("course123");
        request.setUserId("user123");

        when(wfStatusRepo.findWorkflowByBatchAndUser("app123", "user123"))
                .thenReturn(Collections.emptyList());

        Response response = bpWorkFlowService.removeApprovedUser(request, true);

        assertEquals(HttpStatus.NOT_FOUND, response.get(Constants.STATUS));
        assertEquals("No active workflow found for the given applicationId and userId.",
                response.get(Constants.ERROR_MESSAGE));
    }


    @Test
    void testRemoveApprovedUser_NoApprovedRecord() {
        WfRequest request = new WfRequest();
        request.setApplicationId("app123");
        request.setCourseId("course123");
        request.setUserId("user123");

        WfStatusEntity entity = new WfStatusEntity();
        entity.setCurrentStatus("PENDING");

        when(wfStatusRepo.findWorkflowByBatchAndUser("app123", "user123"))
                .thenReturn(List.of(entity));

        Response response = bpWorkFlowService.removeApprovedUser(request, true);

        assertEquals(HttpStatus.BAD_REQUEST, response.get(Constants.STATUS));
        assertEquals("User is not currently in APPROVED state.", response.get(Constants.ERROR_MESSAGE));
    }

    @Test
    void testRemoveApprovedUser_MultipleApprovedRecords() {
        WfRequest request = new WfRequest();
        request.setApplicationId("app123");
        request.setCourseId("course123");
        request.setUserId("user123");

        WfStatusEntity record1 = new WfStatusEntity();
        record1.setCurrentStatus(Constants.APPROVED);

        WfStatusEntity record2 = new WfStatusEntity();
        record2.setCurrentStatus(Constants.APPROVED);

        when(wfStatusRepo.findWorkflowByBatchAndUser("app123", "user123"))
                .thenReturn(List.of(record1, record2));

        Response response = bpWorkFlowService.removeApprovedUser(request, true);

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.get(Constants.STATUS));
        assertEquals("Data inconsistency: Multiple APPROVED workflow records found.",
                response.get(Constants.ERROR_MESSAGE));
    }

    @Test
    void testRemoveApprovedUser_Fails_When_UpdateFieldValuesInvalidJson() throws Exception {
        WfRequest request = new WfRequest();
        request.setApplicationId("app123");
        request.setCourseId("course123");
        request.setUserId("user123");

        WfStatusEntity entity = new WfStatusEntity();
        entity.setCurrentStatus(Constants.APPROVED);
        entity.setUpdateFieldValues("invalid-json");
        entity.setWfId("wf-10");
        entity.setServiceName("svc");
        entity.setRootOrg("root");
        entity.setOrg("org");
        entity.setDeptName("dept");

        when(wfStatusRepo.findWorkflowByBatchAndUser("app123", "user123"))
                .thenReturn(List.of(entity));

        when(mapper.readValue(anyString(), any(TypeReference.class)))
                .thenThrow(new RuntimeException("JSON Parsing Failed"));

        Response response = bpWorkFlowService.removeApprovedUser(request, true);

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.get(Constants.STATUS));
        assertEquals("Invalid updateFieldValues format in workflow record.",
                response.get(Constants.ERROR_MESSAGE));
    }

    @BeforeEach
    void init() {
        lenient().when(cassandraOperation.getRecordsByProperties(anyString(), anyString(), anyMap(), anyList()))
                .thenReturn(Collections.emptyList());
        lenient().when(cassandraOperation.getRecordsByProperties(anyString(), any(), anyMap(), anyList()))
                .thenReturn(Collections.emptyList());

        Map<String, Object> defaultActorProfile = new HashMap<>();
        defaultActorProfile.put("role", "PROGRAM_COORDINATOR");
        defaultActorProfile.put("roles", List.of("PROGRAM_COORDINATOR"));
        defaultActorProfile.put("rootOrg", rootOrg);
        defaultActorProfile.put("org", org);
        defaultActorProfile.put("userId", "actor-default");
        List<Map<String, Object>> orgsMap = new ArrayList<>();
        Map<String, Object> org1 = new HashMap<>();
        org1.put("organisationKey", "org-1");
        org1.put("roles", List.of("PROGRAM_COORDINATOR", "ADMIN"));
        orgsMap.add(org1);

        Map<String, Object> org2 = new HashMap<>();
        org2.put("organisationKey", "org-2");
        org2.put("roles", List.of("MDO", "VIEWER"));
        orgsMap.add(org2);
        defaultActorProfile.put("organisations", orgsMap);
        lenient().when(userUtils.userProfileRead(anyString())).thenAnswer(invocation -> {
            return defaultActorProfile;
        });
        lenient().when(userUtils.userProfileRead(anyString())).thenReturn(defaultActorProfile);
        lenient().when(wfStatusRepo.save(any())).thenAnswer(invocation -> {
            WfStatusEntity e = new WfStatusEntity();
            e.setWfId(UUID.randomUUID().toString());
            e.setCreatedOn(new Date());
            return e;
        });
    }

    private Map<String, Object> buildRequest(String courseId, String batchId, List<String> userIds, String deptName) {
        Map<String, Object> req = new HashMap<>();
        req.put(Constants.COURSE_ID, courseId);
        req.put(Constants.BATCH_ID, batchId);
        if (deptName != null) req.put(Constants.DEPT_NAME, deptName);
        req.put(Constants.USER_IDS, userIds);
        return req;
    }

    private void stubBatchAttributes(long startOffsetSeconds, int currentBatchSize, String batchName) {
        Map<String, Object> batchAttr = new HashMap<>();
        batchAttr.put(Constants.BATCH_ATTRIBUTES, "{\"currentBatchSize\":\"" + currentBatchSize + "\"}");
        // buildBatchAttributesResult casts this value directly to Instant, so it must be stored as
        // an Instant here (not a Date) or every caller of getCurrentBatchAttributes would blow up
        // with a ClassCastException the moment this stub is actually wired up.
        batchAttr.put(Constants.START_DATE, Instant.now().plusSeconds(startOffsetSeconds));
        batchAttr.put(Constants.NAME, batchName);

        // NOTE: previously this method built `batchAttr` and then threw it away without ever
        // stubbing anything, so every caller fell through to Cassandra returning an empty list
        // (the @BeforeEach default), which in turn made configuration.getBpBatchFullValidationExcludeStates()
        // the next unstubbed call encountered - an NPE on the subsequent `.contains(...)` call that was
        // silently swallowed by nominateUsers' own outer catch-all. Both are fixed here so each
        // caller's test actually reaches its named branch instead of always landing on
        // INTERNAL_SERVER_ERROR for the wrong reason.
        // lenient(): a couple of nominateUsers scenarios (e.g. an unrecognized wfApproveType) return
        // early via the switch's default case before ever reaching batch validation, so these two
        // stubs are legitimately unused for them.
        lenient().when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES),
                eq(Constants.TABLE_COURSE_BATCH),
                anyMap(),
                anyList()))
                .thenReturn(List.of(batchAttr));
        lenient().when(configuration.getBpBatchFullValidationExcludeStates()).thenReturn(List.of());
    }

    @Test
    void testNominateUsers_scheduleConflict() {
        String userId = "user-conflict";
        Map<String, Object> request = buildRequest("course-program", "batch-conflict", List.of(userId), "Dept B");

        when(contentReadService.getServiceNameDetails("course-program"))
                .thenReturn(Map.of("wfApprovalType", Constants.ONE_STEP_PC_APPROVAL, "primaryCategory", "Course"));

        stubBatchAttributes(3600L, 10, "Batch Conflict");
        // Force nominateSingleUser's own scheduleConflictCheck(wfRequest) branch to true so this
        // test actually reaches its named SCHEDULE_CONFLICT early-return instead of silently
        // falling through to the outer catch-all (the bug this test used to hide).
        doReturn(true).when(bpWorkFlowService).scheduleConflictCheck(any());

        Map<?, ?> resp = bpWorkFlowService.nominateUsers(root, ORG, "actor-conflict", request).getResult();
        assertEquals(HttpStatus.OK, resp.get(Constants.STATUS));
        List<?> data = (List<?>) resp.get(Constants.DATA);
        Map<?, ?> userResp = (Map<?, ?>) data.get(0);
        assertEquals("SCHEDULE_CONFLICT", userResp.get(Constants.STATUS));
    }

    @Test
    void testNominateUsers_batchStartDateInvalid() {
        String userId = "user-batch-start";
        Map<String, Object> request = buildRequest("course-program", "batch-start-invalid", List.of(userId), "Dept C");

        when(contentReadService.getServiceNameDetails("course-program"))
                .thenReturn(Map.of("wfApprovalType", Constants.ONE_STEP_PC_APPROVAL, "primaryCategory", "Course"));

        // batch start in past -> invalid
        // use negative offset to simulate past
        stubBatchAttributes(-3600L, 10, "Batch Start Invalid");

        Map<?, ?> resp = bpWorkFlowService.nominateUsers(root, ORG, "actor-start", request).getResult();
        assertEquals(HttpStatus.OK, resp.get(Constants.STATUS));
        List<?> data = (List<?>) resp.get(Constants.DATA);
        Map<?, ?> userResp = (Map<?, ?>) data.get(0);
        assertEquals(Constants.BATCH_START_DATE_ERROR, userResp.get(Constants.STATUS));
    }

    @Test
    void testNominateUsers_batchFull() {
        String userId = "user-batch-full";
        Map<String, Object> request = buildRequest("course-program", "batch-full", List.of(userId), "Dept D");

        when(contentReadService.getServiceNameDetails("course-program"))
                .thenReturn(Map.of("wfApprovalType", Constants.ONE_STEP_PC_APPROVAL, "primaryCategory", "Course"));

        // Batch start date is valid (future); force the approved-user count above the batch's
        // capacity so validateBatchEnrolment's own size check is what fails, independent of the
        // Cassandra-derived currentBatchSize arithmetic.
        stubBatchAttributes(3600L, 1, "Batch Full");
        doReturn(5).when(bpWorkFlowService).getTotalApprovedUserCount(any());

        Map<?, ?> resp = bpWorkFlowService.nominateUsers(root, ORG, "actor-full", request).getResult();
        assertEquals(HttpStatus.OK, resp.get(Constants.STATUS));
        List<?> data = (List<?>) resp.get(Constants.DATA);
        Map<?, ?> userResp = (Map<?, ?>) data.get(0);
        assertEquals(Constants.BATCH_SIZE_ERROR, userResp.get(Constants.STATUS));
    }

    @Test
    void testNominateUsers_userAlreadyExists() {
        String userId = "user-exists";
        Map<String, Object> request = buildRequest("course1", "batch-exists", List.of(userId), "Dept E");

        when(contentReadService.getServiceNameDetails("course1"))
                .thenReturn(Map.of("wfApprovalType", Constants.ONE_STEP_PC_APPROVAL, "primaryCategory", "Course"));

        // batch valid
        stubBatchAttributes(3600L, 10, "Batch Exists");

        // simulate an existing active enrollment for this user/course -> nominateSingleUser should
        // mark ALREADY_EXISTS via getActiveEnrollmentForUserAndCourse, rather than this test
        // relying on an unused local WfStatusEntity that was never actually stubbed anywhere.
        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES),
                eq(Constants.USER_ENROLMENTS_V2),
                anyMap(),
                anyList()))
                .thenReturn(List.of(Map.of(Constants.ACTIVE, true)));

        Map<?, ?> resp = bpWorkFlowService.nominateUsers(root, ORG, "actor-exists", request).getResult();
        assertEquals(HttpStatus.OK, resp.get(Constants.STATUS));
        List<?> data = (List<?>) resp.get(Constants.DATA);
        Map<?, ?> userResp = (Map<?, ?>) data.get(0);
        assertEquals(Constants.ALREADY_EXISTS, userResp.get(Constants.STATUS));
    }

    @Test
    void testNominateUsers_kafkaPublishFails_stillCompletesApprovalAndLogsError() {
        String userId = "user-kafka-fail";
        Map<String, Object> request = buildRequest("course-kafka", "batch-kafka", List.of(userId), "Dept Kafka");

        // Deliberately omit "primaryCategory" so context.primaryCategory() is null, covering the
        // false branch of nominateSingleUser's `StringUtils.isNotEmpty(context.primaryCategory())`
        // guard (every other nominateUsers test supplies a non-blank primaryCategory).
        when(contentReadService.getServiceNameDetails("course-kafka"))
                .thenReturn(Map.of("wfApprovalType", Constants.ONE_STEP_MDO_APPROVAL));

        stubBatchAttributes(3600L, 10, "Batch Kafka");

        when(configuration.getWorkFlowNotificationTopic()).thenReturn("notif-topic");
        // The first push throws, so the second push's own topic lookup (getWorkflowApplicationTopic)
        // is never reached - deliberately not stubbed here.
        doThrow(new RuntimeException("kafka down")).when(producer).push(eq("notif-topic"), any());

        Map<?, ?> resp = bpWorkFlowService.nominateUsers(root, ORG, "actor-kafka", request).getResult();

        assertEquals(HttpStatus.OK, resp.get(Constants.STATUS));
        List<?> data = (List<?>) resp.get(Constants.DATA);
        Map<?, ?> userResp = (Map<?, ?>) data.get(0);
        // Kafka publishing failures are caught and logged inside nominateSingleUser without
        // aborting the nomination itself, so the user should still come back APPROVED.
        assertEquals(Constants.APPROVED, userResp.get("status"));
        verify(producer).push(eq("notif-topic"), any());
        verify(producer, never()).push(eq("app-topic"), any());
    }

    @Test
    void testNominateUsers_invalidApprovalType() {
        String userId = "user-invalid";
        Map<String, Object> request = buildRequest("course-invalid", "batch-invalid", List.of(userId), "Dept F");

        when(contentReadService.getServiceNameDetails("course-invalid"))
                .thenReturn(Map.of("wfApprovalType", "UNKNOWN_APPROVAL_TYPE", "primaryCategory", "Course"));

        when(wfStatusRepo.findActiveWorkflows("batch-invalid", userId, Boolean.TRUE))
                .thenReturn(Collections.emptyList());

        stubBatchAttributes(3600L, 10, "Batch Invalid");

        Map<?, ?> resp = bpWorkFlowService.nominateUsers(root, ORG, "actor-invalid", request).getResult();
        assertEquals(HttpStatus.OK, resp.get(Constants.STATUS));
        List<?> data = (List<?>) resp.get(Constants.DATA);
        Map<?, ?> userResp = (Map<?, ?>) data.get(0);
        assertEquals(Constants.INVALID_APPROVAL_TYPE, userResp.get(Constants.STATUS));
    }

    @Test
    void testNominateUsers_noUserIdsProvided() {
        Map<String, Object> request = buildRequest("course1", "batch1", Collections.emptyList(), "Dept G");
        Map<?, ?> resp = bpWorkFlowService.nominateUsers(root, ORG, "actor-req", request).getResult();
        assertEquals(HttpStatus.BAD_REQUEST, resp.get(Constants.STATUS));
        assertEquals("User list cannot be empty", resp.get(Constants.ERROR_MESSAGE));
    }

    @Test
    void testNominateUsers_tooManyUsers() {
        // build >200 user ids
        List<String> bigList = new ArrayList<>();
        for (int i = 0; i < 201; i++) bigList.add("u" + i);
        Map<String, Object> request = buildRequest("course1", "batch1", bigList, "Dept H");
        Map<?, ?> resp = bpWorkFlowService.nominateUsers(root, ORG, "actor-req", request).getResult();
        assertEquals(HttpStatus.BAD_REQUEST, resp.get(Constants.STATUS));
        assertEquals("Max 200 users allowed", resp.get(Constants.ERROR_MESSAGE));
    }

    @Test
    void testNominateUsers_actorSelfForbidden() {
        String userId = "u1";
        Map<String, Object> request = buildRequest("course1", "batch1", List.of(userId), "Dept I");

        // actor has role SELF -> should be forbidden
        Map<String, Object> selfProfile = new HashMap<>();
        selfProfile.put("role", "SELF");
        when(userUtils.userProfileRead("actor-self")).thenReturn(selfProfile);

        Map<?, ?> resp = bpWorkFlowService.nominateUsers(root, ORG, "actor-self", request).getResult();
        assertEquals(HttpStatus.FORBIDDEN, resp.get(Constants.STATUS));
        assertEquals("You do not have permission to nominate users", resp.get(Constants.ERROR_MESSAGE));
    }

    private Map<String, Object> actorProfileWithRole(String... roles) {
        Map<String, Object> orgEntry = new HashMap<>();
        orgEntry.put(Constants.ROLES, List.of(roles));
        Map<String, Object> profile = new HashMap<>();
        profile.put(Constants.ORGANISATIONS, List.of(orgEntry));
        return profile;
    }

    @Test
    void testNominateUsers_success_oneStepMdoApproval_fullHappyPath() throws Exception {
        String userId = "user-success-1";
        Map<String, Object> request = buildRequest("course-success", "batch-success", List.of(userId), "Dept Success");

        when(contentReadService.getServiceNameDetails("course-success"))
                .thenReturn(Map.of("wfApprovalType", Constants.ONE_STEP_MDO_APPROVAL, "primaryCategory", "Course"));
        when(userUtils.userProfileRead("actor-success")).thenReturn(actorProfileWithRole(Constants.PROGRAM_COORDINATOR));

        // One pre-existing active workflow with a blank actorUUID -> treated as SELF, and PC always
        // overrides SELF, so it gets superseded (not blocking) and processing continues.
        WfStatusEntity existingSelfRequest = new WfStatusEntity();
        existingSelfRequest.setWfId("existing-wf-1");
        when(wfStatusRepo.findActiveWorkflows("batch-success", userId, Boolean.TRUE))
                .thenReturn(List.of(existingSelfRequest));

        Map<String, Object> batchDetails = new HashMap<>();
        batchDetails.put(Constants.CURRENT_BATCH_SIZE, 10);
        batchDetails.put(Constants.START_DATE, Date.from(Instant.now().plusSeconds(3600)));
        batchDetails.put(Constants.BATCH_NAME, "Batch Success");
        doReturn(batchDetails).when(bpWorkFlowService).getCurrentBatchAttributes(any(), any());
        doReturn(0).when(bpWorkFlowService).getTotalApprovedUserCount(any());
        when(configuration.getBpBatchFullValidationExcludeStates()).thenReturn(List.of());

        doReturn(Collections.emptyList()).when(bpWorkFlowService).getActiveEnrollmentForUserAndCourse(any(), any());
        doReturn(false).when(bpWorkFlowService).scheduleConflictCheck(any());

        when(mapper.writeValueAsString(any())).thenReturn("[]");
        WfStatusEntity saved = new WfStatusEntity();
        saved.setWfId("new-wf-id");
        when(wfStatusRepo.save(any(WfStatusEntity.class))).thenReturn(saved);
        when(configuration.getWorkFlowNotificationTopic()).thenReturn("notif-topic");
        when(configuration.getWorkflowApplicationTopic()).thenReturn("app-topic");

        Map<?, ?> resp = bpWorkFlowService.nominateUsers(root, ORG, "actor-success", request).getResult();

        assertEquals(HttpStatus.OK, resp.get(Constants.STATUS));
        List<?> data = (List<?>) resp.get(Constants.DATA);
        Map<?, ?> userResp = (Map<?, ?>) data.get(0);
        assertEquals(Constants.APPROVED, userResp.get("status"));
        assertEquals("new-wf-id", userResp.get("wfId"));
        assertEquals("WITHDRAWN", existingSelfRequest.getCurrentStatus());
        verify(wfStatusRepo).save(existingSelfRequest);
        verify(producer).push(eq("notif-topic"), any());
        verify(producer).push(eq("app-topic"), any());
    }

    @Test
    void testNominateUsers_blockedByExistingActiveWorkflow_sameRole_returnsAlreadyExists() {
        String userId = "user-blocked-1";
        Map<String, Object> request = buildRequest("course-blocked", "batch-blocked", List.of(userId), "Dept Blocked");

        when(contentReadService.getServiceNameDetails("course-blocked"))
                .thenReturn(Map.of("wfApprovalType", Constants.ONE_STEP_PC_APPROVAL, "primaryCategory", "Course"));
        when(userUtils.userProfileRead("actor-blocked")).thenReturn(actorProfileWithRole(Constants.PROGRAM_COORDINATOR));

        WfStatusEntity existingPcRequest = new WfStatusEntity();
        existingPcRequest.setWfId("existing-wf-2");
        existingPcRequest.setActorUUID("creator-1");
        when(wfStatusRepo.findActiveWorkflows("batch-blocked", userId, Boolean.TRUE))
                .thenReturn(List.of(existingPcRequest));
        // The existing request's creator also has the PC role -> shouldOverride(PC, PC) is false,
        // so this nomination should be blocked rather than superseding the existing one.
        when(userUtils.userProfileRead("creator-1")).thenReturn(actorProfileWithRole(Constants.PROGRAM_COORDINATOR));

        Map<?, ?> resp = bpWorkFlowService.nominateUsers(root, ORG, "actor-blocked", request).getResult();

        assertEquals(HttpStatus.OK, resp.get(Constants.STATUS));
        List<?> data = (List<?>) resp.get(Constants.DATA);
        Map<?, ?> userResp = (Map<?, ?>) data.get(0);
        assertEquals(Constants.ALREADY_EXISTS, userResp.get(Constants.STATUS));
        verify(wfStatusRepo, never()).save(any(WfStatusEntity.class));
    }


    @Test
    void testReverseApprovedRequest_updatesRequestAndPersistsEntity() {
        WfRequest localWfRequest = new WfRequest();
        localWfRequest.setApplicationId("app123");
        localWfRequest.setWfId("wf123");
        Date createdOn = new Date();
        WfStatusEntity entity = new WfStatusEntity();
        entity.setWfId("wf123");
        entity.setApplicationId("app123");
        entity.setCreatedOn(createdOn);
        entity.setCurrentStatus("APPROVED");
        entity.setLastUpdatedOn(null);
        when(wfStatusRepo.findByApplicationIdAndWfId("app123", "wf123")).thenReturn(entity);
        when(wfStatusRepo.save(any(WfStatusEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        ReflectionTestUtils.invokeMethod(bpWorkFlowService, "reverseApprovedRequest", localWfRequest);
        assertEquals(createdOn.toString(), localWfRequest.getCreatedOn(), "WfRequest.createdOn should be copied from entity.createdOn");
        assertEquals(Constants.SEND_FOR_PC_APPROVAL, entity.getCurrentStatus(), "Entity status should be set to SEND_FOR_PC_APPROVAL");
        assertNotNull(entity.getLastUpdatedOn(), "Entity.lastUpdatedOn should be updated");
        verify(wfStatusRepo).save(entity);
    }

    @Test
    void testIsWithinRange_variousBoundaries() {
        Date start = new Date(1000L);
        Date end = new Date(2000L);
        assertTrue(BPWorkFlowServiceImpl.isWithinRange(new Date(1000L), start, end));
        assertTrue(BPWorkFlowServiceImpl.isWithinRange(new Date(2000L), start, end));
        assertTrue(BPWorkFlowServiceImpl.isWithinRange(new Date(1500L), start, end));
        assertFalse(BPWorkFlowServiceImpl.isWithinRange(new Date(500L), start, end));
        assertFalse(BPWorkFlowServiceImpl.isWithinRange(new Date(2500L), start, end));
    }

    @Test
    void testEnrolBPWorkFlow_volunteerNotEligible_returnsNotAcceptable() {
        wfRequest = getRequest();

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD),
                eq(Constants.TABLE_USER_ROLES),
                eq(Collections.singletonMap(Constants.USER_ID, wfRequest.getUserId())),
                eq(Arrays.asList(Constants.ROLE, Constants.USER_ID)),
                isNull()
        )).thenReturn(Map.of(Constants.RESPONSE, List.of(Map.of(Constants.ROLE, Constants.ROLE_VOLUNTEER))));

        ReflectionTestUtils.setField(bpWorkFlowService, "orgeligibilityIndex", "org_elig_index");
        ReflectionTestUtils.setField(bpWorkFlowService, "orgeligibilityIndexType", "_doc");
        when(elasticsearchServiceManager.readEntity(anyString(), anyString(), anyString())).thenReturn(Collections.emptyMap());

        Response response = bpWorkFlowService.enrolBPWorkFlow("rootOrg", "org", wfRequest);

        assertEquals(HttpStatus.NOT_ACCEPTABLE, response.get(Constants.STATUS));
        assertEquals(Constants.VOLUNTEER_NOT_ELIGIBLE_TO_ENROLL, response.get(Constants.ERROR_MESSAGE));
    }

    @Test
    void testEnrolBPWorkFlow_scheduleConflict_returnsBadRequest() {
        wfRequest = getRequest();

        Map<String, Object> courseBatch = new HashMap<>();
        courseBatch.put(Constants.BATCH_ATTRIBUTES, "{\"currentBatchSize\":\"50\"}");
        courseBatch.put(Constants.START_DATE, Instant.now());
        courseBatch.put(Constants.NAME, "Batch Name");

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES), eq(Constants.TABLE_COURSE_BATCH), anyMap(), anyList()))
                .thenReturn(List.of(courseBatch));
        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES), eq(Constants.TABLE_ENROLMENT_BATCH_LOOKUP), anyMap(), anyList()))
                .thenReturn(Collections.emptyList());
        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD), eq(Constants.TABLE_USER_ROLES), anyMap(), anyList(), isNull()))
                .thenReturn(Collections.emptyMap());
        when(wfStatusRepo.findByApplicationId(any())).thenReturn(new ArrayList<>());

        doReturn(true).when(bpWorkFlowService).scheduleConflictCheck(any());

        Response response = bpWorkFlowService.enrolBPWorkFlow("rootOrg", "org", wfRequest);

        assertEquals(HttpStatus.BAD_REQUEST, response.get(Constants.STATUS));
        assertTrue(response.get(Constants.ERROR_MESSAGE).toString().contains("schedule conflict"));
    }

    @Test
    void testUpdateBPWorkFlow_scheduleConflict_rejectsAndReturnsBadRequest() {
        wfRequest = new WfRequest();
        wfRequest.setApplicationId("batch123");
        wfRequest.setCourseId("course456");
        wfRequest.setAction("ENROLL");
        wfRequest.setUserId("user-1");

        Map<String, Object> courseBatch = new HashMap<>();
        courseBatch.put(Constants.BATCH_ATTRIBUTES, "{\"currentBatchSize\":\"50\"}");
        courseBatch.put(Constants.START_DATE, Instant.now().plus(5, ChronoUnit.DAYS));
        courseBatch.put(Constants.NAME, "Batch A");

        when(configuration.getBpBatchFullValidationExcludeStates()).thenReturn(Collections.singletonList("NONE"));
        when(cassandraOperation.getRecordsByProperties(anyString(), anyString(), anyMap(), anyList()))
                .thenReturn(List.of(courseBatch));
        when(configuration.getConflictRejectReason()).thenReturn("Schedule conflict reason");
        doReturn(true).when(bpWorkFlowService).scheduleConflictCheck(any());

        Response response = bpWorkFlowService.updateBPWorkFlow("root", "org", wfRequest, "userId", "role");

        assertEquals(HttpStatus.BAD_REQUEST, response.get(Constants.STATUS));
        assertEquals("Schedule conflict reason", response.get(Constants.ERROR_MESSAGE));
        assertEquals(Constants.REJECT, wfRequest.getAction());
        verify(workflowservice).workflowTransition("root", "org", wfRequest);
    }

    @Test
    void testGetCurrentBatchAttributes_missingBatchAttributesKey_returnsEmptyMap() {
        Map<String, Object> courseBatch = new HashMap<>();
        courseBatch.put(Constants.NAME, "Batch Without Attributes");
        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES), eq(Constants.TABLE_COURSE_BATCH), anyMap(), anyList()))
                .thenReturn(List.of(courseBatch));

        Map<String, Object> result = bpWorkFlowService.getCurrentBatchAttributes("batch1", "course1");

        assertTrue(result.isEmpty());
    }

    @Test
    void testGetCurrentBatchAttributes_defaultsWhenAttributesIncomplete() {
        Map<String, Object> courseBatch = new HashMap<>();
        courseBatch.put(Constants.BATCH_ATTRIBUTES, "{}");
        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES), eq(Constants.TABLE_COURSE_BATCH), anyMap(), anyList()))
                .thenReturn(List.of(courseBatch));

        Map<String, Object> result = bpWorkFlowService.getCurrentBatchAttributes("batch1", "course1");

        assertEquals(0, result.get(Constants.CURRENT_BATCH_SIZE));
        assertNull(result.get(Constants.ENROLMENT_END_DATE));
        assertNull(result.get(Constants.START_DATE));
        assertEquals("", result.get(Constants.BATCH_NAME));
    }

    @Test
    void testGetCurrentBatchAttributes_batchAttributesJsonIsLiteralNull_defaultsEverything() {
        // Jackson's readValue("null", ...) returns an actual null Map (not an empty one), so
        // buildBatchAttributesResult's own `batchAttributes != null` guard is otherwise always true
        // across every other test in this class - this is the only way to exercise its false outcome,
        // which also short-circuits the batchName ternary's own `batchAttributes != null` check.
        Map<String, Object> courseBatch = new HashMap<>();
        courseBatch.put(Constants.BATCH_ATTRIBUTES, "null");
        courseBatch.put(Constants.NAME, "Should Be Ignored");
        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES), eq(Constants.TABLE_COURSE_BATCH), anyMap(), anyList()))
                .thenReturn(List.of(courseBatch));

        Map<String, Object> result = bpWorkFlowService.getCurrentBatchAttributes("batch1", "course1");

        assertEquals(0, result.get(Constants.CURRENT_BATCH_SIZE));
        assertEquals("", result.get(Constants.BATCH_NAME));
    }

    @Test
    void testUpdateEnrolmentDetails_nullResponse_logsNoResponseAndReverses() {
        wfRequest = new WfRequest();
        wfRequest.setApplicationId("batch123");
        wfRequest.setCourseId("course456");
        wfRequest.setUserId("user789");
        wfRequest.setServiceName(Constants.BLENDED_PROGRAM_SERVICE_NAME);
        wfRequest.setState(Constants.SEND_FOR_PC_APPROVAL);
        wfRequest.setWfId("wf-99");

        Map<String, Object> batchDetails = new HashMap<>();
        batchDetails.put(Constants.BATCH_ATTRIBUTES, "{\"currentBatchSize\":\"10\"}");
        batchDetails.put(Constants.START_DATE, Instant.now());
        batchDetails.put(Constants.NAME, "Batch Name");

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES), eq(Constants.TABLE_COURSE_BATCH), anyMap(), anyList()))
                .thenReturn(Collections.singletonList(batchDetails));
        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES), eq(Constants.TABLE_ENROLMENT_BATCH_LOOKUP), anyMap(), anyList()))
                .thenReturn(List.of(Map.of("active", true)));
        when(configuration.getCourseServiceHost()).thenReturn("http://localhost/");
        when(configuration.getAdminBlendedProgramEnrolEndPoint()).thenReturn("enrol/blended");
        when(requestServiceImpl.fetchResultUsingPost(any(), any(), eq(Map.class), any(HashMap.class)))
                .thenReturn(null);
        when(wfStatusRepo.findByApplicationIdAndWfId("batch123", "wf-99")).thenReturn(null);

        assertDoesNotThrow(() -> bpWorkFlowService.updateEnrolmentDetails(wfRequest));

        verify(requestServiceImpl).fetchResultUsingPost(any(), any(), eq(Map.class), any(HashMap.class));
    }

    @Test
    void testRemoveEnrolmentDetails_nullResponse_logsNoResponse() {
        wfRequest = new WfRequest();
        wfRequest.setApplicationId("batch1");
        wfRequest.setCourseId("course1");
        wfRequest.setUserId("user1");

        when(configuration.getCourseServiceHost()).thenReturn("http://localhost/");
        when(configuration.getAdminUnEnrolEndPoint()).thenReturn("/unenroll");
        when(requestServiceImpl.fetchResultUsingPost(any(), any(), eq(Map.class), any(HashMap.class)))
                .thenReturn(null);

        assertDoesNotThrow(() -> bpWorkFlowService.removeEnrolmentDetails(wfRequest));

        verify(requestServiceImpl).fetchResultUsingPost(any(), any(), eq(Map.class), any(HashMap.class));
    }

    @Test
    void testRemoveBPWorkFlow_currentBehavior_throwsOnBatchStartDateConversion() {
        // NOTE: courseBatchDetails returned by getCurrentBatchAttributes stores START_DATE as a
        // java.util.Date (see buildBatchAttributesResult), but removeBPWorkFlow casts that same
        // value to java.time.Instant. This looks like a pre-existing bug independent of this
        // coverage pass; documenting the current (crashing) behavior rather than changing it.
        wfRequest = new WfRequest();
        wfRequest.setApplicationId("app1");
        wfRequest.setCourseId("course1");
        wfRequest.setUserId("user1");
        wfRequest.setState("APPROVED");

        when(wfStatusRepo.findByApplicationIdAndUserIdAndCurrentStatus(any(), any(), any()))
                .thenReturn(Collections.emptyList());

        assertThrows(NullPointerException.class,
                () -> bpWorkFlowService.removeBPWorkFlow("root", "org", wfRequest, "userId", "role"));
    }

    @Test
    void testRemoveBPWorkFlow_noApprovedLearners_proceedsPastBothBranches() {
        // Stub getCurrentBatchAttributes (via the spy) to hand back START_DATE as an Instant
        // directly, bypassing the pre-existing Date-vs-Instant bug documented above, purely so
        // the rest of removeBPWorkFlow's branch logic (unrelated to that bug) can be exercised.
        wfRequest = new WfRequest();
        wfRequest.setApplicationId("app1");
        wfRequest.setCourseId("course1");
        wfRequest.setUserId("user1");
        wfRequest.setState("APPROVED");

        Map<String, Object> batchDetails = new HashMap<>();
        batchDetails.put(Constants.CURRENT_BATCH_SIZE, 10);
        batchDetails.put(Constants.BATCH_NAME, "Batch X");
        batchDetails.put(Constants.START_DATE, Instant.now());
        doReturn(batchDetails).when(bpWorkFlowService).getCurrentBatchAttributes(any(), any());
        doReturn(0).when(bpWorkFlowService).getTotalApprovedUserCount(any());

        when(wfStatusRepo.findByApplicationIdAndUserIdAndCurrentStatus(any(), any(), any()))
                .thenReturn(Collections.emptyList());
        Response txResponse = new Response();
        when(workflowservice.workflowTransition(any(), any(), any(), any(), any())).thenReturn(txResponse);

        Response response = bpWorkFlowService.removeBPWorkFlow("root", "org", wfRequest, "userId", "role");

        assertEquals(HttpStatus.OK, response.get(Constants.STATUS));
        assertNull(wfRequest.getWfId());
    }

    @Test
    void testRemoveBPWorkFlow_exactlyOneApprovedLearner_setsWfIdFromIt() {
        wfRequest = new WfRequest();
        wfRequest.setApplicationId("app1");
        wfRequest.setCourseId("course1");
        wfRequest.setUserId("user1");
        wfRequest.setState("APPROVED");

        Map<String, Object> batchDetails = new HashMap<>();
        batchDetails.put(Constants.CURRENT_BATCH_SIZE, 10);
        batchDetails.put(Constants.BATCH_NAME, "Batch X");
        batchDetails.put(Constants.START_DATE, Instant.now());
        doReturn(batchDetails).when(bpWorkFlowService).getCurrentBatchAttributes(any(), any());
        doReturn(0).when(bpWorkFlowService).getTotalApprovedUserCount(any());

        WfStatusEntity learner = new WfStatusEntity();
        learner.setWfId("learner-wf-1");
        when(wfStatusRepo.findByApplicationIdAndUserIdAndCurrentStatus(any(), any(), any()))
                .thenReturn(List.of(learner));
        Response txResponse = new Response();
        when(workflowservice.workflowTransition(any(), any(), any(), any(), any())).thenReturn(txResponse);

        Response response = bpWorkFlowService.removeBPWorkFlow("root", "org", wfRequest, "userId", "role");

        assertEquals(HttpStatus.OK, response.get(Constants.STATUS));
        assertEquals("learner-wf-1", wfRequest.getWfId());
    }

    @Test
    void testRemoveBPWorkFlow_multipleApprovedLearnersWithEnrolAccess_setsErrorMessageButStillProceeds() {
        wfRequest = new WfRequest();
        wfRequest.setApplicationId("app1");
        wfRequest.setCourseId("course1");
        wfRequest.setUserId("user1");
        wfRequest.setState("APPROVED");

        Map<String, Object> batchDetails = new HashMap<>();
        batchDetails.put(Constants.CURRENT_BATCH_SIZE, 10);
        batchDetails.put(Constants.BATCH_NAME, "Batch X");
        batchDetails.put(Constants.START_DATE, Instant.now());
        doReturn(batchDetails).when(bpWorkFlowService).getCurrentBatchAttributes(any(), any());
        // totalApprovedUserCount(0) < currentBatchSize(10) -> enrolAccess true, combined with >1 learners.
        doReturn(0).when(bpWorkFlowService).getTotalApprovedUserCount(any());

        WfStatusEntity learner1 = new WfStatusEntity();
        learner1.setWfId("learner-wf-1");
        WfStatusEntity learner2 = new WfStatusEntity();
        learner2.setWfId("learner-wf-2");
        when(wfStatusRepo.findByApplicationIdAndUserIdAndCurrentStatus(any(), any(), any()))
                .thenReturn(List.of(learner1, learner2));
        Response txResponse = new Response();
        when(workflowservice.workflowTransition(any(), any(), any(), any(), any())).thenReturn(txResponse);

        Response response = bpWorkFlowService.removeBPWorkFlow("root", "org", wfRequest, "userId", "role");

        // The ERROR_MESSAGE branch is taken internally, but the method unconditionally reassigns
        // `response` to workflowTransition's result afterwards, so the final response still reflects
        // that (current, pre-existing) behavior rather than the intermediate error.
        assertEquals(HttpStatus.OK, response.get(Constants.STATUS));
        assertNull(wfRequest.getWfId());
    }

    @Test
    void testScheduleConflictCheck_detectsStartDateConflict() {
        WfRequest req = new WfRequest();
        req.setUserId("user1");
        req.setCourseId("course1");
        req.setApplicationId("batch1");

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES), eq(Constants.USER_ENROLMENTS_V2), anyMap(), anyList()))
                .thenReturn(List.of(Map.of(Constants.ACTIVE, true, Constants.COURSE_ID, "other-course", Constants.BATCH_ID, "other-batch")));

        Instant newStart = Instant.now();
        Instant newEnd = Instant.now().plusSeconds(86400);
        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES), eq(Constants.TABLE_COURSE_BATCH), anyMap(), anyList()))
                .thenReturn(List.of(Map.of(Constants.START_DATE, newStart, Constants.END_DATE, newEnd)))
                .thenReturn(List.of(Map.of(
                        Constants.START_DATE, newStart.plusSeconds(1800),
                        Constants.END_DATE, newEnd.plusSeconds(1800))));

        boolean conflict = bpWorkFlowService.scheduleConflictCheck(req);

        assertTrue(conflict);
    }

    @Test
    void testScheduleConflictCheck_noOverlap_returnsFalse() {
        WfRequest req = new WfRequest();
        req.setUserId("user1");
        req.setCourseId("course1");
        req.setApplicationId("batch1");

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES), eq(Constants.USER_ENROLMENTS_V2), anyMap(), anyList()))
                .thenReturn(Collections.emptyList());
        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES), eq(Constants.TABLE_COURSE_BATCH), anyMap(), anyList()))
                .thenReturn(Collections.emptyList());

        boolean conflict = bpWorkFlowService.scheduleConflictCheck(req);

        assertFalse(conflict);
    }

    @Test
    void testEnrollmentDateValidations_endDateWithinRange_returnsTrue() {
        Date[] rangeStart = {new Date(1000L)};
        Date[] rangeEnd = {new Date(5000L)};
        List<Map<String, Object>> enrolled = List.of(Map.of(
                Constants.START_DATE, Instant.ofEpochMilli(100L),
                Constants.END_DATE, Instant.ofEpochMilli(3000L)
        ));

        boolean result = bpWorkFlowService.enrollmentDateValidations(enrolled, rangeStart, rangeEnd);

        assertTrue(result);
    }

    @Test
    void testEnrollmentDateValidations_noOverlap_returnsFalse() {
        Date[] rangeStart = {new Date(1000L)};
        Date[] rangeEnd = {new Date(2000L)};
        List<Map<String, Object>> enrolled = List.of(Map.of(
                Constants.START_DATE, Instant.ofEpochMilli(5000L),
                Constants.END_DATE, Instant.ofEpochMilli(6000L)
        ));

        boolean result = bpWorkFlowService.enrollmentDateValidations(enrolled, rangeStart, rangeEnd);

        assertFalse(result);
    }

    @Test
    void testGetCourseBatchDetails_withCourseAndBatchIds_returnsFilteredList() {
        List<Map<String, Object>> userEnrollmentBatchDetailsList = List.of(
                Map.of(Constants.COURSE_ID, "course1", Constants.BATCH_ID, "batch1")
        );
        List<Map<String, Object>> cassandraResult = List.of(Map.of("end_date", Instant.now()));

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES), eq(Constants.TABLE_COURSE_BATCH), anyMap(), anyList()))
                .thenReturn(cassandraResult);

        List<Map<String, Object>> result = bpWorkFlowService.getCourseBatchDetails(userEnrollmentBatchDetailsList);

        assertEquals(1, result.size());
    }

    @Test
    void testGetCourseBatchDetails_emptyInput_returnsEmptyList() {
        List<Map<String, Object>> result = bpWorkFlowService.getCourseBatchDetails(Collections.emptyList());

        assertTrue(result.isEmpty());
    }

    @Test
    void testGetCourseBatchDetails_filtersNullMissingAndNullEndDateEntries() {
        // getCourseBatchDetails' own result-filtering lambda short-circuits on 3 conditions
        // (item != null, item.containsKey("end_date"), item.get("end_date") != null); the only
        // other test for this method exercises just the all-true combination, so exercise the
        // other 3 outcomes here: a null list entry, an entry missing the key entirely, and an
        // entry with the key present but mapped to an explicit null, alongside one valid entry.
        List<Map<String, Object>> userEnrollmentBatchDetailsList = List.of(
                Map.of(Constants.COURSE_ID, "course1", Constants.BATCH_ID, "batch1")
        );

        List<Map<String, Object>> cassandraResult = new ArrayList<>();
        cassandraResult.add(null);
        cassandraResult.add(new HashMap<>()); // missing "end_date" key entirely
        Map<String, Object> explicitNullEndDate = new HashMap<>();
        explicitNullEndDate.put("end_date", null);
        cassandraResult.add(explicitNullEndDate);
        Map<String, Object> valid = new HashMap<>();
        valid.put("end_date", Instant.now());
        cassandraResult.add(valid);

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES), eq(Constants.TABLE_COURSE_BATCH), anyMap(), anyList()))
                .thenReturn(cassandraResult);

        List<Map<String, Object>> result = bpWorkFlowService.getCourseBatchDetails(userEnrollmentBatchDetailsList);

        assertEquals(1, result.size());
        assertSame(valid, result.get(0));
    }

    @Test
    void testGetTotalApprovedUserCount_filtersNullMissingAndFalseActiveEntries() {
        // getTotalApprovedUserCount's own filter has the same 3-condition short-circuit shape
        // (item != null, item.containsKey("active"), (boolean) item.get("active")); every other
        // test that exercises this method indirectly only ever supplies items that are either
        // all-true or missing the "active" key outright, so directly exercise a null entry and an
        // explicit active=false entry here too, alongside one counted active=true entry.
        WfRequest request = new WfRequest();
        request.setApplicationId("batch-count");

        List<Map<String, Object>> lookupResult = new ArrayList<>();
        lookupResult.add(null);
        lookupResult.add(Map.of("someOtherKey", "x")); // missing "active" key entirely
        lookupResult.add(Map.of("active", false));
        lookupResult.add(Map.of("active", true));

        when(cassandraOperation.getRecordsByProperties(
                eq(Constants.KEYSPACE_SUNBIRD_COURSES), eq(Constants.TABLE_ENROLMENT_BATCH_LOOKUP), anyMap(), anyList()))
                .thenReturn(lookupResult);

        int result = bpWorkFlowService.getTotalApprovedUserCount(request);

        assertEquals(1, result);
    }

    @Test
    void testGetTotalUserEnrolCountForBatch_filtersExcludedStates() {
        WfStatusEntity included = new WfStatusEntity();
        included.setCurrentStatus("ENROLL_IS_IN_PROGRESS");
        WfStatusEntity excluded = new WfStatusEntity();
        excluded.setCurrentStatus("WITHDRAWN");

        when(wfStatusRepo.findByApplicationId("app1")).thenReturn(List.of(included, excluded));
        when(configuration.getBpBatchFullValidationExcludeStates()).thenReturn(List.of("WITHDRAWN"));

        int count = bpWorkFlowService.getTotalUserEnrolCountForBatch("app1");

        assertEquals(1, count);
    }

    @Test
    void testProcessWFRequest_enrollInProgress_success() {
        wfRequest = new WfRequest();
        wfRequest.setWfId("wf1");
        wfRequest.setAction("APPROVE");
        wfRequest.setCourseId("course1");
        wfRequest.setServiceName("svc1");
        wfRequest.setActorUserId("actor1");
        wfRequest.setDeptName("dept");
        wfRequest.setComment("comment");
        wfRequest.setUpdateFieldValues(new ArrayList<>());

        WfStatusEntity wfStatusEntity = new WfStatusEntity();
        wfStatusEntity.setWfId("wf1");
        wfStatusEntity.setCurrentStatus(Constants.ENROLL_IS_IN_PROGRESS);

        when(wfStatusRepo.findByWfId("wf1")).thenReturn(wfStatusEntity);
        when(contentReadService.getServiceNameDetails("course1")).thenReturn(null);

        WfAction action = new WfAction();
        action.setAction("APPROVE");
        action.setNextState("APPROVED");

        WfStatus currentState = new WfStatus();
        currentState.setState(Constants.ENROLL_IS_IN_PROGRESS);
        currentState.setActions(List.of(action));

        WfStatus nextState = new WfStatus();
        nextState.setState("APPROVED");
        nextState.setIsLastState(true);

        WorkFlowModel model = new WorkFlowModel();
        model.setWfstates(List.of(currentState, nextState));

        doReturn(model).when(bpWorkFlowService).getWorkFlowConfig("svc1");
        when(configuration.getWorkflowApplicationTopic()).thenReturn("app-topic");
        when(configuration.getWorkFlowNotificationTopic()).thenReturn("notif-topic");

        bpWorkFlowService.processWFRequest(wfRequest);

        assertEquals("APPROVED", wfStatusEntity.getCurrentStatus());
        verify(wfStatusRepo).save(wfStatusEntity);
        verify(producer).push("app-topic", wfRequest);
        verify(producer).push("notif-topic", wfRequest);
    }

    @Test
    void testProcessWFRequest_enrollInProgress_usesServiceNameFromCourseDetails_whenWfApprovalTypePresent() {
        wfRequest = new WfRequest();
        wfRequest.setWfId("wf1");
        wfRequest.setAction("APPROVE");
        wfRequest.setCourseId("course1");
        // Deliberately different from the courseDetails-provided service name below, to prove
        // the courseDetails value wins over wfRequest.getServiceName() when both are present.
        wfRequest.setServiceName("svc-should-be-ignored");
        wfRequest.setActorUserId("actor1");
        wfRequest.setDeptName("dept");
        wfRequest.setComment("comment");
        wfRequest.setUpdateFieldValues(new ArrayList<>());

        WfStatusEntity wfStatusEntity = new WfStatusEntity();
        wfStatusEntity.setWfId("wf1");
        wfStatusEntity.setCurrentStatus(Constants.ENROLL_IS_IN_PROGRESS);

        when(wfStatusRepo.findByWfId("wf1")).thenReturn(wfStatusEntity);
        when(contentReadService.getServiceNameDetails("course1"))
                .thenReturn(Map.of(Constants.WF_APPROVAL_TYPE, "svc1"));

        WfAction action = new WfAction();
        action.setAction("APPROVE");
        action.setNextState("APPROVED");

        WfStatus currentState = new WfStatus();
        currentState.setState(Constants.ENROLL_IS_IN_PROGRESS);
        currentState.setActions(List.of(action));

        WfStatus nextState = new WfStatus();
        nextState.setState("APPROVED");
        nextState.setIsLastState(true);

        WorkFlowModel model = new WorkFlowModel();
        model.setWfstates(List.of(currentState, nextState));

        doReturn(model).when(bpWorkFlowService).getWorkFlowConfig("svc1");
        when(configuration.getWorkflowApplicationTopic()).thenReturn("app-topic");
        when(configuration.getWorkFlowNotificationTopic()).thenReturn("notif-topic");

        bpWorkFlowService.processWFRequest(wfRequest);

        assertEquals("APPROVED", wfStatusEntity.getCurrentStatus());
        verify(bpWorkFlowService).getWorkFlowConfig("svc1");
        verify(bpWorkFlowService, never()).getWorkFlowConfig("svc-should-be-ignored");
    }

    @Test
    void testProcessWFRequest_unknownCurrentState_isSkippedWithoutException() {
        wfRequest = new WfRequest();
        wfRequest.setWfId("wf1");
        wfRequest.setAction("APPROVE");
        wfRequest.setCourseId("course1");
        wfRequest.setServiceName("svc1");

        WfStatusEntity wfStatusEntity = new WfStatusEntity();
        wfStatusEntity.setWfId("wf1");
        wfStatusEntity.setCurrentStatus("SOME_UNKNOWN_STATE");

        when(wfStatusRepo.findByWfId("wf1")).thenReturn(wfStatusEntity);

        assertDoesNotThrow(() -> bpWorkFlowService.processWFRequest(wfRequest));
    }

    @Test
    void testProcessWFRequest_approvalState_success() {
        wfRequest = new WfRequest();
        wfRequest.setWfId("wf2");
        wfRequest.setAction("APPROVE");
        wfRequest.setServiceName("svc-approval");
        wfRequest.setActorUserId("actor1");
        wfRequest.setDeptName("dept");
        wfRequest.setComment("comment");
        wfRequest.setUpdateFieldValues(new ArrayList<>());

        WfStatusEntity wfStatusEntity = new WfStatusEntity();
        wfStatusEntity.setWfId("wf2");
        wfStatusEntity.setCurrentStatus(Constants.ONE_STEP_PC_APPROVAL);

        when(wfStatusRepo.findByWfId("wf2")).thenReturn(wfStatusEntity);

        WfAction action = new WfAction();
        action.setAction("APPROVE");
        action.setNextState("APPROVED");

        WfStatus currentState = new WfStatus();
        currentState.setState(Constants.ONE_STEP_PC_APPROVAL);
        currentState.setActions(List.of(action));

        WfStatus nextState = new WfStatus();
        nextState.setState("APPROVED");
        nextState.setIsLastState(false);

        WorkFlowModel model = new WorkFlowModel();
        model.setWfstates(List.of(currentState, nextState));

        doReturn(model).when(bpWorkFlowService).getWorkFlowConfig("svc-approval");
        when(configuration.getWorkflowApplicationTopic()).thenReturn("app-topic");
        when(configuration.getWorkFlowNotificationTopic()).thenReturn("notif-topic");

        bpWorkFlowService.processWFRequest(wfRequest);

        assertEquals("APPROVED", wfStatusEntity.getCurrentStatus());
        assertTrue(wfStatusEntity.getInWorkflow());
        verify(wfStatusRepo).save(wfStatusEntity);
        verify(producer).push("app-topic", wfRequest);
        verify(producer).push("notif-topic", wfRequest);
    }

    @Test
    void testGenerateUserApprovalCsv_noDataFound_returnsNotFound() {
        SearchCriteria criteria = new SearchCriteria();
        mockResponse = new Response();
        mockResponse.put(Constants.DATA, null);

        when(workflowservice.applicationsSearch(any(), any(), any(), any())).thenReturn(mockResponse);

        ResponseEntity<ByteArrayResource> response = bpWorkFlowService.generateUserApprovalCsv(criteria);

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertTrue(new String(response.getBody().getByteArray()).contains("No data found"));
    }

    @Test
    void extractUserRole_shouldReturnPC_whenProgramCoordinatorRole() throws Exception {
        Map<String, Object> profile = new HashMap<>();
        Map<String, Object> orgMap = new HashMap<>();
        orgMap.put(Constants.ROLES, List.of(Constants.PROGRAM_COORDINATOR));
        profile.put(Constants.ORGANISATIONS, List.of(orgMap));

        Method method = BPWorkFlowServiceImpl.class.getDeclaredMethod("extractUserRole", Map.class);
        method.setAccessible(true);
        String role = (String) method.invoke(bpWorkFlowService, profile);

        assertEquals(Constants.PC, role);
    }

    @Test
    void extractUserRole_shouldReturnPC_whenBpProgramTrainerRole() throws Exception {
        Map<String, Object> profile = new HashMap<>();
        Map<String, Object> orgMap = new HashMap<>();
        orgMap.put(Constants.ROLES, List.of(Constants.BP_PROGRAM_TRAINER));
        profile.put(Constants.ORGANISATIONS, List.of(orgMap));

        Method method = BPWorkFlowServiceImpl.class.getDeclaredMethod("extractUserRole", Map.class);
        method.setAccessible(true);
        String role = (String) method.invoke(bpWorkFlowService, profile);

        assertEquals(Constants.PC, role);
    }

    @Test
    void extractUserRole_shouldReturnSelf_whenNeitherCoordinatorNorTrainerNorAdminRole() throws Exception {
        Map<String, Object> profile = new HashMap<>();
        Map<String, Object> orgMap = new HashMap<>();
        orgMap.put(Constants.ROLES, List.of("SOME_OTHER_ROLE"));
        profile.put(Constants.ORGANISATIONS, List.of(orgMap));

        Method method = BPWorkFlowServiceImpl.class.getDeclaredMethod("extractUserRole", Map.class);
        method.setAccessible(true);
        String role = (String) method.invoke(bpWorkFlowService, profile);

        assertEquals(Constants.SELF, role);
    }

    @Test
    void extractUserRole_shouldReturnMDO_whenMdoAdminRole() throws Exception {
        Map<String, Object> profile = new HashMap<>();
        Map<String, Object> orgMap = new HashMap<>();
        orgMap.put(Constants.ROLES, List.of(Constants.MDO_ADMIN));
        profile.put(Constants.ORGANISATIONS, List.of(orgMap));

        Method method = BPWorkFlowServiceImpl.class.getDeclaredMethod("extractUserRole", Map.class);
        method.setAccessible(true);
        String role = (String) method.invoke(bpWorkFlowService, profile);

        assertEquals(Constants.MDO, role);
    }

    @Test
    void extractUserRole_shouldReturnMDO_whenMdoLeaderRole() throws Exception {
        Map<String, Object> profile = new HashMap<>();
        Map<String, Object> orgMap = new HashMap<>();
        orgMap.put(Constants.ROLES, List.of(Constants.MDO_LEADER));
        profile.put(Constants.ORGANISATIONS, List.of(orgMap));

        Method method = BPWorkFlowServiceImpl.class.getDeclaredMethod("extractUserRole", Map.class);
        method.setAccessible(true);
        String role = (String) method.invoke(bpWorkFlowService, profile);

        assertEquals(Constants.MDO, role);
    }

    @Test
    void extractUserRole_shouldReturnSelf_whenOrgRolesIsNullOrEmpty() throws Exception {
        Map<String, Object> profile = new HashMap<>();
        Map<String, Object> orgWithNullRoles = new HashMap<>();
        orgWithNullRoles.put(Constants.ROLES, null);
        Map<String, Object> orgWithEmptyRoles = new HashMap<>();
        orgWithEmptyRoles.put(Constants.ROLES, Collections.emptyList());
        profile.put(Constants.ORGANISATIONS, List.of(orgWithNullRoles, orgWithEmptyRoles));

        Method method = BPWorkFlowServiceImpl.class.getDeclaredMethod("extractUserRole", Map.class);
        method.setAccessible(true);
        String role = (String) method.invoke(bpWorkFlowService, profile);

        assertEquals(Constants.SELF, role);
    }

    @Test
    void extractUserRole_shouldReturnSelf_whenOrganisationsIsMalformed() throws Exception {
        Map<String, Object> profile = new HashMap<>();
        // Not a List -> triggers a ClassCastException inside the try block, caught and logged,
        // falling back to SELF instead of propagating.
        profile.put(Constants.ORGANISATIONS, "not-a-list");

        Method method = BPWorkFlowServiceImpl.class.getDeclaredMethod("extractUserRole", Map.class);
        method.setAccessible(true);
        String role = (String) method.invoke(bpWorkFlowService, profile);

        assertEquals(Constants.SELF, role);
    }

    private static final String DETAILS_CONTENT_ID = "do_details_123";
    private static final String DETAILS_TOKEN = "details-token";
    private static final String DETAILS_USER_ID = "details-user-1";
    private static final List<String> DETAILS_SERVICE_NAMES =
            Arrays.asList(Constants.BLENDED_PROGRAM_SERVICE_NAME, Constants.ONE_STEP_MDO_APPROVAL);

    @Test
    void getWorkflowDetailsByContentId_returnsUserRecordsForContentLatestFirst() {
        WfStatusEntity latest = new WfStatusEntity();
        latest.setContentId(DETAILS_CONTENT_ID);
        WfStatusEntity older = new WfStatusEntity();
        older.setContentId(DETAILS_CONTENT_ID);
        List<WfStatusEntity> records = Arrays.asList(latest, older);
        when(accessTokenValidator.fetchUserIdFromAccessToken(DETAILS_TOKEN)).thenReturn(DETAILS_USER_ID);
        when(configuration.getBpWorkflowServiceNames()).thenReturn(DETAILS_SERVICE_NAMES);
        when(wfStatusRepo.findByContentIdAndUserIdAndServiceNames(DETAILS_CONTENT_ID, DETAILS_USER_ID, DETAILS_SERVICE_NAMES))
                .thenReturn(records);

        Response response = bpWorkFlowService.getWorkflowDetailsByContentId(DETAILS_CONTENT_ID, null, DETAILS_TOKEN);

        assertEquals(HttpStatus.OK, response.get(Constants.STATUS));
        assertEquals(Constants.SUCCESSFUL, response.get(Constants.MESSAGE));
        assertEquals(records, response.get(Constants.DATA));
    }

    @Test
    void getWorkflowDetailsByContentId_returnsEmptyDataWhenNoWorkflow() {
        when(accessTokenValidator.fetchUserIdFromAccessToken(DETAILS_TOKEN)).thenReturn(DETAILS_USER_ID);
        when(configuration.getBpWorkflowServiceNames()).thenReturn(DETAILS_SERVICE_NAMES);
        when(wfStatusRepo.findByContentIdAndUserIdAndServiceNames(DETAILS_CONTENT_ID, DETAILS_USER_ID, DETAILS_SERVICE_NAMES))
                .thenReturn(new ArrayList<>());

        Response response = bpWorkFlowService.getWorkflowDetailsByContentId(DETAILS_CONTENT_ID, null, DETAILS_TOKEN);

        assertEquals(HttpStatus.OK, response.get(Constants.STATUS));
        assertTrue(((List<?>) response.get(Constants.DATA)).isEmpty());
    }

    @Test
    void getWorkflowDetailsByContentId_blendedProgramServiceNameUsesConfiguredList() {
        when(accessTokenValidator.fetchUserIdFromAccessToken(DETAILS_TOKEN)).thenReturn(DETAILS_USER_ID);
        when(configuration.getBpWorkflowServiceNames()).thenReturn(DETAILS_SERVICE_NAMES);
        when(wfStatusRepo.findByContentIdAndUserIdAndServiceNames(DETAILS_CONTENT_ID, DETAILS_USER_ID, DETAILS_SERVICE_NAMES))
                .thenReturn(new ArrayList<>());

        Response response = bpWorkFlowService.getWorkflowDetailsByContentId(
                DETAILS_CONTENT_ID, "BlendedProgram", DETAILS_TOKEN);

        assertEquals(HttpStatus.OK, response.get(Constants.STATUS));
        verify(wfStatusRepo).findByContentIdAndUserIdAndServiceNames(DETAILS_CONTENT_ID, DETAILS_USER_ID, DETAILS_SERVICE_NAMES);
    }

    @Test
    void getWorkflowDetailsByContentId_otherServiceNameIsUsedAsIs() {
        List<String> expected = Collections.singletonList(Constants.ONE_STEP_PC_APPROVAL);
        when(accessTokenValidator.fetchUserIdFromAccessToken(DETAILS_TOKEN)).thenReturn(DETAILS_USER_ID);
        when(wfStatusRepo.findByContentIdAndUserIdAndServiceNames(DETAILS_CONTENT_ID, DETAILS_USER_ID, expected))
                .thenReturn(new ArrayList<>());

        Response response = bpWorkFlowService.getWorkflowDetailsByContentId(
                DETAILS_CONTENT_ID, Constants.ONE_STEP_PC_APPROVAL, DETAILS_TOKEN);

        assertEquals(HttpStatus.OK, response.get(Constants.STATUS));
        verify(configuration, never()).getBpWorkflowServiceNames();
    }

    @Test
    void getWorkflowDetailsByContentId_invalidTokenReturnsBadRequest() {
        when(accessTokenValidator.fetchUserIdFromAccessToken(DETAILS_TOKEN)).thenReturn(null);

        Response response = bpWorkFlowService.getWorkflowDetailsByContentId(DETAILS_CONTENT_ID, null, DETAILS_TOKEN);

        assertEquals(HttpStatus.BAD_REQUEST, response.get(Constants.STATUS));
        assertEquals(Constants.INVALID_USER_TOKEN, response.get(Constants.ERROR_MESSAGE));
        verifyNoInteractions(wfStatusRepo);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void getWorkflowDetailsByContentId_blankContentIdReturnsBadRequest(String contentId) {
        when(accessTokenValidator.fetchUserIdFromAccessToken(DETAILS_TOKEN)).thenReturn(DETAILS_USER_ID);

        Response response = bpWorkFlowService.getWorkflowDetailsByContentId(contentId, null, DETAILS_TOKEN);

        assertEquals(HttpStatus.BAD_REQUEST, response.get(Constants.STATUS));
        assertEquals(Constants.CONTENT_ID_MANDATORY, response.get(Constants.ERROR_MESSAGE));
        verifyNoInteractions(wfStatusRepo);
    }

    @Test
    void getWorkflowDetailsByContentId_nullContentIdReturnsBadRequest() {
        when(accessTokenValidator.fetchUserIdFromAccessToken(DETAILS_TOKEN)).thenReturn(DETAILS_USER_ID);

        Response response = bpWorkFlowService.getWorkflowDetailsByContentId(null, null, DETAILS_TOKEN);

        assertEquals(HttpStatus.BAD_REQUEST, response.get(Constants.STATUS));
        verifyNoInteractions(wfStatusRepo);
    }

    @Test
    void getWorkflowDetailsByContentId_databaseErrorReturnsInternalServerError() {
        when(accessTokenValidator.fetchUserIdFromAccessToken(DETAILS_TOKEN)).thenReturn(DETAILS_USER_ID);
        when(configuration.getBpWorkflowServiceNames()).thenReturn(DETAILS_SERVICE_NAMES);
        when(wfStatusRepo.findByContentIdAndUserIdAndServiceNames(anyString(), anyString(), anyList()))
                .thenThrow(new org.springframework.dao.DataAccessResourceFailureException("db down"));

        Response response = bpWorkFlowService.getWorkflowDetailsByContentId(DETAILS_CONTENT_ID, null, DETAILS_TOKEN);

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.get(Constants.STATUS));
        assertEquals(Constants.WORKFLOW_DETAILS_FETCH_ERROR, response.get(Constants.ERROR_MESSAGE));
    }

    @Test
    void getWorkflowDetailsByContentId_connectionFailureReturnsInternalServerError() {
        when(accessTokenValidator.fetchUserIdFromAccessToken(DETAILS_TOKEN)).thenReturn(DETAILS_USER_ID);
        when(configuration.getBpWorkflowServiceNames()).thenReturn(DETAILS_SERVICE_NAMES);
        when(wfStatusRepo.findByContentIdAndUserIdAndServiceNames(anyString(), anyString(), anyList()))
                .thenThrow(new org.springframework.transaction.CannotCreateTransactionException("no connection"));

        Response response = bpWorkFlowService.getWorkflowDetailsByContentId(DETAILS_CONTENT_ID, null, DETAILS_TOKEN);

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.get(Constants.STATUS));
        assertEquals(Constants.WORKFLOW_DETAILS_FETCH_ERROR, response.get(Constants.ERROR_MESSAGE));
    }

    @Test
    void saveEnrollUserIntoWfStatus_storesCourseIdAsContentId() {
        WfRequest request = getRequest();
        ArgumentCaptor<WfStatusEntity> captor = ArgumentCaptor.forClass(WfStatusEntity.class);

        ReflectionTestUtils.invokeMethod(bpWorkFlowService, "saveEnrollUserIntoWfStatus", "rootOrg", "org", request);

        verify(wfStatusRepo).save(captor.capture());
        assertEquals(request.getCourseId(), captor.getValue().getContentId());
        assertEquals(request.getApplicationId(), captor.getValue().getApplicationId());
    }

    @Test
    void saveAdminEnrollUserIntoWfStatus_storesCourseIdAsContentId() {
        WfRequest request = getRequest();
        request.setServiceName(Constants.BLENDED_PROGRAM_SERVICE_NAME);
        ArgumentCaptor<WfStatusEntity> captor = ArgumentCaptor.forClass(WfStatusEntity.class);

        ReflectionTestUtils.invokeMethod(bpWorkFlowService, "saveAdminEnrollUserIntoWfStatus", "rootOrg", "org", request);

        verify(wfStatusRepo).save(captor.capture());
        assertEquals(request.getCourseId(), captor.getValue().getContentId());
        assertEquals(Constants.BLENDED_PROGRAM_SERVICE_NAME, captor.getValue().getServiceName());
    }

    @Test
    void persistApprovedStateDirectly_storesCourseIdAsContentId() {
        WfRequest request = getRequest();
        request.setServiceName(Constants.BLENDED_PROGRAM_SERVICE_NAME);
        ArgumentCaptor<WfStatusEntity> captor = ArgumentCaptor.forClass(WfStatusEntity.class);
        when(wfStatusRepo.save(any(WfStatusEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ReflectionTestUtils.invokeMethod(bpWorkFlowService, "persistApprovedStateDirectly", request, "rootOrg", "org");

        verify(wfStatusRepo).save(captor.capture());
        assertEquals(request.getCourseId(), captor.getValue().getContentId());
        assertEquals(Constants.APPROVED, captor.getValue().getCurrentStatus());
    }

}
