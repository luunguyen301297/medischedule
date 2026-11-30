package vn.medischedule.billing.service;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import vn.medischedule.billing.domain.MedicalService;
import vn.medischedule.billing.domain.MedicalService.Type;
import vn.medischedule.billing.dto.BillingDtos.ServiceRequest;
import vn.medischedule.billing.dto.BillingDtos.ServiceResponse;
import vn.medischedule.billing.repository.MedicalServiceRepository;
import vn.medischedule.clinic.dto.ClinicDtos.SpecialtyOption;
import vn.medischedule.clinic.service.ClinicCatalogService;
import vn.medischedule.common.exception.ApiException;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Unit test bảng giá (spec price-list AC-04..09, AC-14). */
class PriceListServiceTest {

    MedicalServiceRepository repo = mock(MedicalServiceRepository.class);
    ClinicCatalogService catalog = mock(ClinicCatalogService.class);
    PriceListService service = new PriceListService(repo, catalog);

    {
        when(catalog.activeSpecialtyOptions()).thenReturn(List.of(new SpecialtyOption(3L, "Nhi")));
        when(catalog.listSpecialties()).thenReturn(List.of());
        when(repo.saveAndFlush(any())).thenAnswer(inv -> {
            MedicalService s = inv.getArgument(0);
            if (s.getId() == null) {
                s.setId(1L);
            }
            return s;
        });
    }

    static ServiceRequest req(String name, Type type, Long specialtyId, long price) {
        return new ServiceRequest(name, type, specialtyId, BigDecimal.valueOf(price));
    }

    static void assertCode(Runnable r, String code) {
        assertThatThrownBy(r::run).isInstanceOf(ApiException.class).extracting("code").isEqualTo(code);
    }

    @Test
    void createTrimsNameAndSaves() {
        ServiceResponse r = service.create(req("  Phí  khám Nhi ", Type.CONSULT, 3L, 150_000));
        assertThat(r.name()).isEqualTo("Phí khám Nhi");
        assertThat(r.active()).isTrue();
        verify(repo).existsActiveName("Phí khám Nhi", "CONSULT", 3L, 0L);
    }

    @Test
    void designationFeeNeedsSpecialty() {
        assertCode(() -> service.create(req("Phí chỉ định", Type.DESIGNATION_FEE, null, 100_000)), "SPECIALTY_REQUIRED");
    }

    @Test
    void inactiveSpecialtyRejected() {
        assertCode(() -> service.create(req("Phí khám", Type.CONSULT, 9L, 100_000)), "SPECIALTY_INVALID");
    }

    @Test
    void secondActiveDesignationFeeRejected() {
        when(repo.existsByTypeAndSpecialtyIdAndActiveTrueAndIdNot(Type.DESIGNATION_FEE, 3L, 0L)).thenReturn(true);
        assertCode(() -> service.create(req("Phí chỉ định Nhi 2", Type.DESIGNATION_FEE, 3L, 100_000)),
                "DESIGNATION_FEE_EXISTS");
        verify(repo, never()).saveAndFlush(any());
    }

    @Test
    void duplicateNameRejected() {
        when(repo.existsActiveName(anyString(), anyString(), any(), anyLong())).thenReturn(true);
        assertCode(() -> service.create(req("Công thức máu", Type.LAB, null, 120_000)), "SERVICE_NAME_EXISTS");
    }

    @Test
    void uniqueIndexRaceMapsTo409() {
        doThrow(new DataIntegrityViolationException("x",
                new SQLException("duplicate key value violates unique constraint \"uq_service_designation_fee_specialty\""))).when(repo).saveAndFlush(any());
        assertCode(() -> service.create(req("Phí chỉ định Nhi", Type.DESIGNATION_FEE, 3L, 100_000)),
                "DESIGNATION_FEE_EXISTS");
    }

    @Test
    void updatePriceOfOwnFeeExcludesSelfAndKeepsInactiveSpecialty() {
        MedicalService s = existing(5L, "Phí chỉ định Nhi", Type.DESIGNATION_FEE, 3L, true);
        when(catalog.activeSpecialtyOptions()).thenReturn(List.of()); // khoa đã ngừng nhưng không đổi khoa (AC-10)
        service.update(5L, req("Phí chỉ định Nhi", Type.DESIGNATION_FEE, 3L, 130_000));
        assertThat(s.getPrice()).isEqualByComparingTo(BigDecimal.valueOf(130_000));
        verify(repo).existsByTypeAndSpecialtyIdAndActiveTrueAndIdNot(Type.DESIGNATION_FEE, 3L, 5L);
    }

    @Test
    void reopenChecksUniquenessFirst() {
        MedicalService s = existing(5L, "Phí chỉ định Nhi", Type.DESIGNATION_FEE, 3L, false);
        when(repo.existsByTypeAndSpecialtyIdAndActiveTrueAndIdNot(Type.DESIGNATION_FEE, 3L, 5L)).thenReturn(true);
        assertCode(() -> service.setActive(5L, true), "DESIGNATION_FEE_EXISTS");
        assertThat(s.isActive()).isFalse();

        service.setActive(5L, false);
        verify(repo).saveAndFlush(s);
    }

    @Test
    void designationFeeZeroWhenMissing() {
        MedicalService fee = existing(5L, "Phí", Type.DESIGNATION_FEE, 3L, true);
        when(repo.findFirstByTypeAndSpecialtyIdAndActiveTrue(Type.DESIGNATION_FEE, 3L)).thenReturn(Optional.of(fee));
        assertThat(service.designationFee(3L)).isEqualByComparingTo(BigDecimal.valueOf(100_000));
        assertThat(service.designationFee(4L)).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(service.designationFee(null)).isEqualByComparingTo(BigDecimal.ZERO);
    }

    private MedicalService existing(Long id, String name, Type type, Long specialtyId, boolean active) {
        MedicalService s = new MedicalService();
        s.setId(id);
        s.setName(name);
        s.setType(type);
        s.setSpecialtyId(specialtyId);
        s.setPrice(BigDecimal.valueOf(100_000));
        s.setActive(active);
        when(repo.findById(eq(id))).thenReturn(Optional.of(s));
        return s;
    }
}
