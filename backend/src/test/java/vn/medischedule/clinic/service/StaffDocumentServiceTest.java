package vn.medischedule.clinic.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.medischedule.clinic.domain.Staff;
import vn.medischedule.clinic.domain.StaffDocument;
import vn.medischedule.clinic.domain.StaffDocumentType;
import vn.medischedule.clinic.repository.StaffDocumentRepository;
import vn.medischedule.clinic.repository.StaffRepository;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.storage.service.StorageService;
import vn.medischedule.storage.service.StorageService.StoredObject;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Unit test (không Spring, không DB, MinIO mock): rule giấy tờ chuyên môn của nhân viên. */
class StaffDocumentServiceTest {

    StaffRepository staff = mock(StaffRepository.class);
    StaffDocumentRepository documents = mock(StaffDocumentRepository.class);
    StorageService storage = mock(StorageService.class);
    StaffDocumentService service = new StaffDocumentService(staff, documents, storage);

    Staff st = new Staff();
    MockMultipartFile pdf = new MockMultipartFile("file", "cc.pdf", "application/pdf", new byte[]{1, 2, 3});

    @BeforeEach
    void setUp() {
        st.setId(5L);
        st.setUserId(50L);
        when(staff.findByUserId(50L)).thenReturn(Optional.of(st));
        when(staff.findByUserId(99L)).thenReturn(Optional.empty());
        when(storage.uploadPrivate(any(), anyString(), any(), anyLong(), any(), any())).thenReturn("private/k.pdf");
        when(documents.saveAndFlush(any())).thenAnswer(i -> {
            StaffDocument d = i.getArgument(0);
            d.setId(1L);
            return d;
        });
    }

    @AfterEach
    void clearSync() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void addSavesTrimmedNameTypeAndFileInfo() {
        var res = service.add(50L, "LICENSE", "  Chứng chỉ hành nghề  ", pdf, 1L);
        assertThat(res.name()).isEqualTo("Chứng chỉ hành nghề");
        assertThat(res.type()).isEqualTo(StaffDocumentType.LICENSE);
        assertThat(res.contentType()).isEqualTo("application/pdf");
        assertThat(res.sizeBytes()).isEqualTo(3);
        assertThat(res.uploadedAt()).isNotNull();
        verify(storage).uploadPrivate(eq(pdf), eq("staff-documents/5"), eq(StaffDocumentService.FILE_TYPES),
                eq(StaffDocumentService.MAX_FILE_BYTES), any(), any());
    }

    @Test
    void noStaffProfileIsNotFoundAndNothingUploaded() {
        assertCode(() -> service.add(99L, "LICENSE", "A", pdf, 1L), "STAFF_PROFILE_NOT_FOUND");
        verifyNoInteractions(storage);
        assertThat(service.list(99L)).isEmpty();
    }

    @Test
    void invalidNameTypeOrMissingFileRejectedBeforeUpload() {
        assertCode(() -> service.add(50L, "LICENSE", "   ", pdf, 1L), "INVALID_DOCUMENT_NAME");
        assertCode(() -> service.add(50L, "LICENSE", "x".repeat(151), pdf, 1L), "INVALID_DOCUMENT_NAME");
        assertCode(() -> service.add(50L, "PASSPORT", "A", pdf, 1L), "INVALID_DOCUMENT_TYPE");
        assertCode(() -> service.add(50L, null, "A", pdf, 1L), "INVALID_DOCUMENT_TYPE");
        assertCode(() -> service.add(50L, "DEGREE", "A", null, 1L), "INVALID_DOCUMENT_FILE");
        assertCode(() -> service.add(50L, "DEGREE", "A",
                new MockMultipartFile("file", "e.pdf", "application/pdf", new byte[0]), 1L), "INVALID_DOCUMENT_FILE");
        verifyNoInteractions(storage);
        verify(documents, never()).saveAndFlush(any());
    }

    @Test
    void nameOf150CharsIsAccepted() {
        assertThat(service.add(50L, "OTHER", "x".repeat(150), pdf, 1L).name()).hasSize(150);
    }

    @Test
    void twentyFirstDocumentIsRejectedWithConflict() {
        when(documents.countByStaffId(5L)).thenReturn(20L);
        assertThatThrownBy(() -> service.add(50L, "LICENSE", "A", pdf, 1L))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("DOCUMENT_LIMIT_REACHED");
                    assertThat(e.getStatus().value()).isEqualTo(409);
                });
        verifyNoInteractions(storage);
    }

    @Test
    void dbFailureAfterUploadDeletesUploadedObject() {
        doThrow(new IllegalStateException("db down")).when(documents).saveAndFlush(any());
        assertThatThrownBy(() -> service.add(50L, "LICENSE", "A", pdf, 1L)).hasMessage("db down");
        verify(storage).delete("private/k.pdf");
    }

    @Test
    void deleteRemovesRowAndDeletesObjectOnlyAfterCommit() {
        when(documents.findById(1L)).thenReturn(Optional.of(doc(1L, "private/a.png")));
        TransactionSynchronizationManager.initSynchronization();

        service.delete(1L);

        verify(documents).delete(any());
        verify(storage, never()).delete(anyString());
        List<TransactionSynchronization> syncs = TransactionSynchronizationManager.getSynchronizations();
        syncs.forEach(TransactionSynchronization::afterCommit);
        verify(storage).delete("private/a.png");
    }

    @Test
    void unknownDocumentIsNotFoundForReadAndDelete() {
        when(documents.findById(7L)).thenReturn(Optional.empty());
        assertCode(() -> service.read(7L), "DOCUMENT_NOT_FOUND");
        assertCode(() -> service.delete(7L), "DOCUMENT_NOT_FOUND");
        verifyNoInteractions(storage);
    }

    @Test
    void readUsesStoredKeyAndStoredContentType() {
        when(documents.findById(1L)).thenReturn(Optional.of(doc(1L, "private/a.png")));
        when(storage.read("private/a.png")).thenReturn(new StoredObject(new byte[]{9}, "binary/octet-stream"));
        var f = service.read(1L);
        assertThat(f.contentType()).isEqualTo("image/png");
        assertThat(f.name()).isEqualTo("Bằng");
        assertThat(f.bytes()).containsExactly(9);
    }

    @Test
    void listMapsDocumentsWithoutObjectKey() {
        when(documents.findByStaffIdOrderByUploadedAtDescIdDesc(5L)).thenReturn(List.of(doc(2L, "private/b.png")));
        assertThat(service.list(50L)).singleElement().satisfies(d -> {
            assertThat(d.id()).isEqualTo(2L);
            assertThat(d.toString()).doesNotContain("private/");
        });
    }

    private StaffDocument doc(Long id, String key) {
        StaffDocument d = new StaffDocument();
        d.setId(id);
        d.setStaff(st);
        d.setType(StaffDocumentType.DEGREE);
        d.setName("Bằng");
        d.setObjectKey(key);
        d.setContentType("image/png");
        d.setSizeBytes(1);
        return d;
    }

    private static void assertCode(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOf(ApiException.class).extracting("code").isEqualTo(code);
    }
}
