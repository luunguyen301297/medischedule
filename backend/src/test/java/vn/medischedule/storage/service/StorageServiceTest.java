package vn.medischedule.storage.service;

import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import vn.medischedule.common.config.AppProperties;
import vn.medischedule.common.exception.ApiException;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Unit test (MinIO mock): kiểm loại/kích thước file và tiền tố khoá công khai / riêng tư. */
class StorageServiceTest {

    MinioClient minio = mock(MinioClient.class);
    StorageService storage = new StorageService(minio,
            new AppProperties(null, null, null, new AppProperties.Minio("http://x", "a", "s", "bucket"), null));

    static final Map<String, String> DOC_TYPES = Map.of("image/png", "png", "application/pdf", "pdf");
    static final ApiException TYPE = ApiException.badRequest("BAD_TYPE", "loại");
    static final ApiException SIZE = ApiException.badRequest("TOO_BIG", "cỡ");

    @Test
    void publicImageStillLimitedTo5MbAfterMultipartRaisedTo10Mb() throws Exception {
        var big = new MockMultipartFile("file", "a.png", "image/png", new byte[5 * 1024 * 1024 + 1]);
        assertThatThrownBy(() -> storage.uploadPublicImage(big))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("IMAGE_TOO_LARGE");
        verify(minio, never()).putObject(any());
    }

    @Test
    void publicImageGoesUnderSite() {
        String key = storage.uploadPublicImage(new MockMultipartFile("file", "a.png", "image/png", new byte[10]));
        assertThat(key).startsWith("site/").endsWith(".png");
    }

    @Test
    void privateFileGoesUnderPrivateFolderWithExtensionFromType() throws Exception {
        String key = storage.uploadPrivate(new MockMultipartFile("file", "x.bin", "application/pdf", new byte[10]),
                "staff-documents/7", DOC_TYPES, 100, TYPE, SIZE);
        assertThat(key).startsWith("private/staff-documents/7/").endsWith(".pdf");
        var args = ArgumentCaptor.forClass(PutObjectArgs.class);
        verify(minio).putObject(args.capture());
        assertThat(args.getValue().object()).isEqualTo(key);
        assertThat(args.getValue().bucket()).isEqualTo("bucket");
    }

    @Test
    void privateFileRejectsWrongTypeMissingTypeAndOversize() throws Exception {
        assertThatThrownBy(() -> storage.uploadPrivate(new MockMultipartFile("f", "a.gif", "image/gif", new byte[1]),
                "d", DOC_TYPES, 100, TYPE, SIZE)).isSameAs(TYPE);
        assertThatThrownBy(() -> storage.uploadPrivate(new MockMultipartFile("f", "a", null, new byte[1]),
                "d", DOC_TYPES, 100, TYPE, SIZE)).isSameAs(TYPE);
        assertThatThrownBy(() -> storage.uploadPrivate(new MockMultipartFile("f", "a.png", "image/png", new byte[101]),
                "d", DOC_TYPES, 100, TYPE, SIZE)).isSameAs(SIZE);
        verify(minio, never()).putObject(any());
    }

    @Test
    void deleteSwallowsMinioErrors() throws Exception {
        doThrow(new RuntimeException("down")).when(minio).removeObject(any(RemoveObjectArgs.class));
        assertThatCode(() -> storage.delete("private/x")).doesNotThrowAnyException();
        verify(minio).removeObject(any(RemoveObjectArgs.class));
    }
}
