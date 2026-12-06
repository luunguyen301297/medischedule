package vn.medischedule.storage.web;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.storage.service.StorageService;
import vn.medischedule.storage.service.StorageService.StoredObject;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** Unit test: đường file công khai chỉ phục vụ site/, không bao giờ đọc private/. */
class FileControllerTest {

    StorageService storage = mock(StorageService.class);
    FileController controller = new FileController(storage);

    @Test
    void servesSiteImage() {
        when(storage.read("site/a.png")).thenReturn(new StoredObject(new byte[]{1}, "image/png"));
        assertThat(controller.get(req("/api/public/files/site/a.png")).getBody()).containsExactly(1);
    }

    @Test
    void rejectsKeysOutsideSiteOrWithDotDot() {
        for (String uri : new String[]{"/api/public/files/private/staff-documents/1/x.pdf",
                "/api/public/files/site/../private/x.pdf"}) {
            assertThatThrownBy(() -> controller.get(req(uri)))
                    .isInstanceOf(ApiException.class).extracting("code").isEqualTo("FILE_NOT_FOUND");
        }
        verify(storage, never()).read(anyString());
    }

    private static MockHttpServletRequest req(String uri) {
        return new MockHttpServletRequest("GET", uri);
    }
}
