package vn.medischedule.support.web;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import vn.medischedule.auth.security.AuthUser;
import vn.medischedule.common.exception.ApiException;
import vn.medischedule.support.service.CustomerIdentity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Phân quyền phía khách: suy chủ hội thoại từ JWT / mã trình duyệt (AC-12, AC-13, TL Action Item 1). */
class SupportCustomerIdentityTest {

    static final String TOKEN = "0b5b8e1c-2f3a-4a8b-9a7e-1d2c3b4a5f60";

    @Test
    void patientJwtWinsOverVisitorHeader() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("Authorization", "Bearer ok");
        req.addHeader("X-Visitor-Token", TOKEN);
        CustomerIdentity who = SupportCustomerController.identity(new AuthUser(20L, "b@x.vn", "PATIENT"), req);
        assertThat(who.patientUserId()).isEqualTo(20L);
        assertThat(who.isVisitor()).isFalse();
    }

    @Test
    void staffRolesAreForbidden() {
        for (String role : new String[] {"DOCTOR", "RECEPTIONIST", "PHARMACIST", "ADMIN", "SUPPORT"}) {
            assertThatThrownBy(() -> SupportCustomerController.identity(new AuthUser(1L, "s@x.vn", role),
                    new MockHttpServletRequest()))
                    .isInstanceOf(ApiException.class)
                    .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN))
                    .extracting("code").isEqualTo("SUPPORT_CUSTOMER_ONLY");
        }
    }

    @Test
    void expiredOrInvalidJwtIs401NotSilentVisitor() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("Authorization", "Bearer expired");
        req.addHeader("X-Visitor-Token", TOKEN);
        assertThatThrownBy(() -> SupportCustomerController.identity(null, req))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));
    }

    @Test
    void visitorNeedsAUuidToken() {
        assertThatThrownBy(() -> SupportCustomerController.identity(null, new MockHttpServletRequest()))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("VISITOR_TOKEN_REQUIRED");
        MockHttpServletRequest bad = new MockHttpServletRequest();
        bad.addHeader("X-Visitor-Token", "1");
        assertThatThrownBy(() -> SupportCustomerController.identity(null, bad))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("VISITOR_TOKEN_REQUIRED");

        MockHttpServletRequest ok = new MockHttpServletRequest();
        ok.addHeader("X-Visitor-Token", TOKEN);
        CustomerIdentity who = SupportCustomerController.identity(null, ok);
        assertThat(who.isVisitor()).isTrue();
        assertThat(who.visitorTokenHash()).isNotEqualTo(TOKEN).hasSize(64);
    }
}
