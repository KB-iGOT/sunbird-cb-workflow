package org.sunbird.workflow.utils;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.sunbird.workflow.config.Configuration;
import org.sunbird.workflow.config.Constants;
import org.sunbird.workflow.exception.BadRequestException;
import org.sunbird.workflow.exception.InvalidDataInputException;
import org.sunbird.workflow.models.WfAction;
import org.sunbird.workflow.models.WfRequest;
import org.sunbird.workflow.models.WfStatus;
import org.sunbird.workflow.models.WorkFlowModel;
import org.sunbird.workflow.postgres.entity.WfStatusEntity;
import org.sunbird.workflow.postgres.repo.WfStatusRepo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkflowHelperUtilTest {

    @Mock
    private Configuration configuration;

    @Mock
    private WfStatusRepo wfStatusRepo;

    private final ObjectMapper mapper = new ObjectMapper();

    private WfRequest validWfRequest() {
        WfRequest req = new WfRequest();
        req.setState("DRAFT");
        req.setApplicationId("app1");
        req.setActorUserId("actor1");
        req.setUserId("user1");
        req.setAction("SEND_FOR_APPROVAL");
        req.setServiceName(Constants.PROFILE_SERVICE_NAME);
        HashMap<String, Object> field = new HashMap<>();
        field.put(Constants.TO_VALUE, Map.of("name", "newName"));
        req.setUpdateFieldValues(List.of(field));
        return req;
    }

    @Test
    void testValidateWfRequest_validRequest_doesNotThrow() {
        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> WorkflowHelperUtil.validateWfRequest(validWfRequest()));
    }

    @Test
    void testValidateWfRequest_withdrawAction_bypassesFieldValuesCheck() {
        WfRequest req = validWfRequest();
        req.setAction(Constants.WITHDRAW);
        req.setUpdateFieldValues(new ArrayList<>());
        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> WorkflowHelperUtil.validateWfRequest(req));
    }

    @Test
    void testValidateWfRequest_missingFieldValues_nonWithdrawAction_throws() {
        WfRequest req = validWfRequest();
        req.setUpdateFieldValues(new ArrayList<>());
        assertThrows(InvalidDataInputException.class, () -> WorkflowHelperUtil.validateWfRequest(req));
    }

    @Test
    void testValidateWfRequest_missingState_throws() {
        WfRequest req = validWfRequest();
        req.setState(null);
        assertThrows(InvalidDataInputException.class, () -> WorkflowHelperUtil.validateWfRequest(req));
    }

    @Test
    void testGetWfAction_found() {
        WfAction action = new WfAction();
        action.setAction("APPROVE");
        WfStatus status = new WfStatus();
        status.setActions(List.of(action));

        WfAction result = WorkflowHelperUtil.getWfAction("APPROVE", status);
        assertEquals("APPROVE", result.getAction());
    }

    @Test
    void testGetWfAction_notFound_throws() {
        WfAction action = new WfAction();
        action.setAction("APPROVE");
        WfStatus status = new WfStatus();
        status.setActions(List.of(action));

        assertThrows(BadRequestException.class, () -> WorkflowHelperUtil.getWfAction("REJECT", status));
    }

    @Test
    void testGetWfAction_emptyActions_throws() {
        WfStatus status = new WfStatus();
        status.setActions(new ArrayList<>());
        assertThrows(BadRequestException.class, () -> WorkflowHelperUtil.getWfAction("APPROVE", status));
    }

    @Test
    void testGetWfStatus_found() {
        WfStatus status = new WfStatus();
        status.setState("DRAFT");
        WorkFlowModel model = new WorkFlowModel();
        model.setWfstates(List.of(status));

        WfStatus result = WorkflowHelperUtil.getWfStatus("DRAFT", model);
        assertEquals("DRAFT", result.getState());
    }

    @Test
    void testGetWfStatus_notFound_throws() {
        WfStatus status = new WfStatus();
        status.setState("DRAFT");
        WorkFlowModel model = new WorkFlowModel();
        model.setWfstates(List.of(status));

        assertThrows(BadRequestException.class, () -> WorkflowHelperUtil.getWfStatus("UNKNOWN", model));
    }

    @Test
    void testAppendBaseWorkflowConfigUri_knownService() {
        when(configuration.getLmsServiceHost()).thenReturn("http://lms");
        when(configuration.getProfileServiceConfigPath()).thenReturn("/profile/path");

        StringBuilder uri = new StringBuilder();
        WorkflowHelperUtil.appendBaseWorkflowConfigUri(configuration, uri, Constants.PROFILE_SERVICE_NAME);

        assertEquals("http://lms/profile/path", uri.toString());
    }

    @Test
    void testAppendBaseWorkflowConfigUri_unknownService_isNoOp() {
        StringBuilder uri = new StringBuilder();
        WorkflowHelperUtil.appendBaseWorkflowConfigUri(configuration, uri, "someUnknownServiceName");

        assertEquals("", uri.toString());
    }

    @Test
    void testAppendMultilevelEnrolConfigUri_knownService() {
        when(configuration.getLmsServiceHost()).thenReturn("http://lms");
        when(configuration.getMultilevelBPEnrolEndPoint()).thenReturn("/multilevel/");

        StringBuilder uri = new StringBuilder();
        WorkflowHelperUtil.appendMultilevelEnrolConfigUri(configuration, uri, Constants.ONE_STEP_PC_APPROVAL);

        assertEquals("http://lms/multilevel/" + Constants.ONE_STEP_PC_APPROVAL, uri.toString());
    }

    @Test
    void testAppendMultilevelEnrolConfigUri_unknownService_isNoOp() {
        StringBuilder uri = new StringBuilder();
        WorkflowHelperUtil.appendMultilevelEnrolConfigUri(configuration, uri, "someUnknownServiceName");

        assertEquals("", uri.toString());
    }

    @Test
    void testAddRequestTypeInProfileWF_group() {
        WfRequest req = new WfRequest();
        HashMap<String, Object> field = new HashMap<>();
        field.put(Constants.TO_VALUE, Map.of("group", "g1"));
        req.setUpdateFieldValues(List.of(field));

        WorkflowHelperUtil.addRequestTypeInProfileWF(req);
        assertEquals("GROUP_CHANGE", req.getRequestType());
    }

    @Test
    void testAddRequestTypeInProfileWF_defaultKey() {
        WfRequest req = new WfRequest();
        HashMap<String, Object> field = new HashMap<>();
        field.put(Constants.TO_VALUE, Map.of("someOtherKey", "v"));
        req.setUpdateFieldValues(List.of(field));

        WorkflowHelperUtil.addRequestTypeInProfileWF(req);
        assertEquals("someOtherKey", req.getRequestType());
    }

    @Test
    void testIsWFRequestExist_nullRequest_throws() {
        assertThrows(IllegalArgumentException.class, () -> WorkflowHelperUtil.isWFRequestExist(null, wfStatusRepo, mapper));
    }

    @Test
    void testIsWFRequestExist_matchFound() throws Exception {
        WfRequest req = validWfRequest();
        req.setWfId("newWfId");

        WfStatusEntity existing = new WfStatusEntity();
        existing.setWfId("existingWfId");
        existing.setUpdateFieldValues(mapper.writeValueAsString(List.of(Map.of(Constants.TO_VALUE, Map.of("name", "oldName")))));

        when(wfStatusRepo.getPendingRequests(req.getUserId(), req.getServiceName(), Constants.SEND_FOR_APPROVAL))
                .thenReturn(List.of(existing));

        Map<String, Object> result = WorkflowHelperUtil.isWFRequestExist(req, wfStatusRepo, mapper);

        assertTrue((Boolean) result.get(Constants.IS_WF_REQUEST_EXIST));
        assertEquals("existingWfId", result.get(Constants.WF_ID_CONSTANT));
    }

    @Test
    void testIsWFRequestExist_noMatch_emptyToValue() throws Exception {
        WfRequest req = validWfRequest();
        req.setWfId("newWfId");

        WfStatusEntity existing = new WfStatusEntity();
        existing.setWfId("existingWfId");
        existing.setUpdateFieldValues(mapper.writeValueAsString(List.of(Map.of(Constants.TO_VALUE, Map.of()))));

        when(wfStatusRepo.getPendingRequests(req.getUserId(), req.getServiceName(), Constants.SEND_FOR_APPROVAL))
                .thenReturn(List.of(existing));

        Map<String, Object> result = WorkflowHelperUtil.isWFRequestExist(req, wfStatusRepo, mapper);

        assertFalse((Boolean) result.get(Constants.IS_WF_REQUEST_EXIST));
        assertEquals("newWfId", result.get(Constants.WF_ID_CONSTANT));
    }

    @Test
    void testAddModificationEntry_allowedAction_appendsHistory() throws Exception {
        when(configuration.getModificationRecordAllowActions()).thenReturn("SEND_FOR_APPROVAL,APPROVE");
        WfStatusEntity entity = new WfStatusEntity();
        entity.setModificationHistory(null);

        WorkflowHelperUtil.addModificationEntry(configuration, mapper, entity, "user1", "SEND_FOR_APPROVAL", "LEARNER");

        assertTrue(entity.getModificationHistory().contains("user1"));
    }

    @Test
    void testAddModificationEntry_disallowedAction_noOp() throws Exception {
        when(configuration.getModificationRecordAllowActions()).thenReturn("APPROVE");
        WfStatusEntity entity = new WfStatusEntity();
        entity.setModificationHistory(null);

        WorkflowHelperUtil.addModificationEntry(configuration, mapper, entity, "user1", "SEND_FOR_APPROVAL", "LEARNER");

        assertEquals(null, entity.getModificationHistory());
    }
}
