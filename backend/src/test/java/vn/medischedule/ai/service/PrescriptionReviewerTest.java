package vn.medischedule.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.medischedule.emr.service.DoctorEmrService;
import vn.medischedule.emr.service.DoctorEmrService.ClinicalNote;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.ReviewDrug;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.ReviewInput;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.SafetyWarning;
import vn.medischedule.pharmacy.service.DoctorPrescriptionService;
import vn.medischedule.pharmacy.service.PrescriptionReviewRequested;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PrescriptionReviewerTest {

    private static final PrescriptionReviewRequested EVENT = new PrescriptionReviewRequested(7L, "fp");
    private static final ReviewInput INPUT = new ReviewInput(50L, 70, "Nam", "Penicillin",
            List.of(new ReviewDrug(1L, "Ibuprofen 400mg", "Ibuprofen", "Viên", 10, "Mỗi lần 1 viên", (short) 5, "Sáng · ngay sau khi ăn")),
            List.of(), List.of());

    private final ObjectMapper json = new ObjectMapper();
    private final DoctorPrescriptionService prescriptions = mock(DoctorPrescriptionService.class);
    private final DoctorEmrService emr = mock(DoctorEmrService.class);
    private HttpServer server;
    private volatile String content;
    private volatile String sent;
    private volatile int status = 200;
    private PrescriptionReviewer reviewer;

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", ex -> {
            sent = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            byte[] body = json.writeValueAsBytes(Map.of("choices", List.of(Map.of("message", Map.of("content", content)))));
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(status, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        server.start();
        reviewer = new PrescriptionReviewer(prescriptions, emr, json,
                "http://127.0.0.1:" + server.getAddress().getPort() + "/v1", "m");
        when(prescriptions.reviewInput(7L, "fp")).thenReturn(Optional.of(INPUT));
        when(emr.clinicalNote(50L)).thenReturn(new ClinicalNote("K25", "Loét dạ dày", "Suy thận độ 3"));
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
        reviewer.stop();
    }

    @Test
    void savesFindingsWithDrug() {
        content = "{\"findings\":[{\"drug\":1,\"issue\":\"Tránh NSAID khi loét dạ dày\"},{\"drug\":9,\"issue\":\"Khác\"}]}";
        reviewer.review(EVENT);
        verify(prescriptions).finishReview(7L, "fp", List.of(
                new SafetyWarning("AI", 1L, "Ibuprofen 400mg", "Ibuprofen", "Ibuprofen 400mg: Tránh NSAID khi loét dạ dày"),
                new SafetyWarning("AI", null, null, null, "Khác")), "m");
        assertThat(sent).contains("70 tuổi", "Loét dạ dày", "Suy thận độ 3", "Penicillin");
    }

    @Test
    void emptyFindingsMeansReviewed() {
        content = "{\"findings\":[]}";
        reviewer.review(EVENT);
        verify(prescriptions).finishReview(7L, "fp", List.of(), "m");
    }

    /** Lỗi hay kết quả không đọc được không bao giờ thành "không có vấn đề" (AC-11). */
    @Test
    void failureIsNeverReportedAsClean() {
        for (String bad : List.of("", "Đơn ổn", "{}", "{\"findings\":[{\"drug\":1}]}", "{\"findings\":[{\"drug\":1,\"issue\":\"cắt")) {
            content = bad;
            reviewer.review(EVENT);
        }
        content = "{\"findings\":[]}";
        status = 500;
        reviewer.review(EVENT);
        verify(prescriptions, org.mockito.Mockito.times(6)).finishReview(eq(7L), eq("fp"), isNull(), any());
        verify(prescriptions, never()).finishReview(any(), any(), org.mockito.ArgumentMatchers.notNull(), any());
    }

    @Test
    void staleRequestNeverCallsAi() {
        when(prescriptions.reviewInput(7L, "fp")).thenReturn(Optional.empty());
        reviewer.review(EVENT);
        assertThat(sent).isNull();
        verify(prescriptions, never()).finishReview(any(), any(), any(), any());
    }
}
