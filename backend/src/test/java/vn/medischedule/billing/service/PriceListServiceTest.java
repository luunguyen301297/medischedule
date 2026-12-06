package vn.medischedule.billing.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import vn.medischedule.billing.domain.MedicalService;
import vn.medischedule.billing.domain.MedicalService.Type;
import vn.medischedule.billing.dto.BillingDtos.ServiceRequest;
import vn.medischedule.billing.dto.BillingDtos.ServiceResponse;
import vn.medischedule.billing.dto.BillingDtos.SpecialtyFeeRequest;
import vn.medischedule.billing.dto.BillingDtos.SpecialtyFeeRow;
import vn.medischedule.billing.repository.MedicalServiceRepository;
import vn.medischedule.clinic.dto.ClinicDtos.SpecialtyOption;
import vn.medischedule.clinic.dto.ClinicDtos.SpecialtyResponse;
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

/** Unit test bảng giá (spec price-list AC-04..09, AC-14; spec modify-price-list-specialty-fee). */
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
        ServiceResponse r = service.create(req("  Công  thức máu ", Type.LAB, 3L, 150_000));
        assertThat(r.name()).isEqualTo("Công thức máu");
        assertThat(r.active()).isTrue();
        verify(repo).existsActiveName("Công thức máu", "LAB", 3L, 0L);
    }

    @Test
    void createSharedConsultAllowed() {
        ServiceResponse r = service.create(req("Phí khám tổng quát", Type.CONSULT, null, 100_000));
        assertThat(r.specialtyId()).isNull();
        verify(repo).saveAndFlush(any());
    }

    @Test
    void createSpecialtyTabTypesRejected() {
        assertCode(() -> service.create(req("Phí chỉ định", Type.DESIGNATION_FEE, null, 100_000)), "USE_SPECIALTY_TAB");
        assertCode(() -> service.create(req("Phí chỉ định Nhi", Type.DESIGNATION_FEE, 3L, 100_000)), "USE_SPECIALTY_TAB");
        assertCode(() -> service.create(req("Phí khám Nhi", Type.CONSULT, 3L, 100_000)), "USE_SPECIALTY_TAB");
        verify(repo, never()).saveAndFlush(any());
    }

    @Test
    void updateOldSpecialtyTabItemRejected() {
        existing(5L, "Phí khám Nhi", Type.CONSULT, 3L, true);
        existing(6L, "Phí chỉ định Nhi", Type.DESIGNATION_FEE, 3L, true);
        // body đổi sang loại hợp lệ nhưng mục cũ thuộc tab Theo chuyên khoa vẫn bị từ chối
        assertCode(() -> service.update(5L, req("Phí khám", Type.CONSULT, null, 1)), "USE_SPECIALTY_TAB");
        assertCode(() -> service.update(6L, req("Xét nghiệm", Type.LAB, null, 1)), "USE_SPECIALTY_TAB");
        verify(repo, never()).saveAndFlush(any());
    }

    @Test
    void inactiveSpecialtyRejected() {
        assertCode(() -> service.create(req("Công thức máu", Type.LAB, 9L, 100_000)), "SPECIALTY_INVALID");
    }

    @Test
    void reopenSecondConsultOfSpecialtyRejected() {
        MedicalService s = existing(5L, "Phí khám Nhi cũ", Type.CONSULT, 3L, false);
        when(repo.existsByTypeAndSpecialtyIdAndActiveTrueAndIdNot(Type.CONSULT, 3L, 5L)).thenReturn(true);
        assertCode(() -> service.setActive(5L, true), "CONSULT_FEE_EXISTS");
        assertThat(s.isActive()).isFalse();
        verify(repo, never()).saveAndFlush(any());
    }

    @Test
    void reopenSharedConsultSkipsSpecialtyCheck() {
        existing(5L, "Phí khám tổng quát", Type.CONSULT, null, false);
        service.setActive(5L, true);
        verify(repo, never()).existsByTypeAndSpecialtyIdAndActiveTrueAndIdNot(any(), any(), anyLong());
    }

    @Test
    void duplicateNameRejected() {
        when(repo.existsActiveName(anyString(), anyString(), any(), anyLong())).thenReturn(true);
        assertCode(() -> service.create(req("Công thức máu", Type.LAB, null, 120_000)), "SERVICE_NAME_EXISTS");
    }

    @Test
    void uniqueIndexRaceMapsTo409() {
        existing(5L, "Phí chỉ định Nhi", Type.DESIGNATION_FEE, 3L, false);
        doThrow(duplicate("uq_service_designation_fee_specialty")).when(repo).saveAndFlush(any());
        assertCode(() -> service.setActive(5L, true), "DESIGNATION_FEE_EXISTS");
        reset(repo);
        existing(6L, "Phí khám Nhi", Type.CONSULT, 3L, false);
        doThrow(duplicate("uq_service_consult_specialty")).when(repo).saveAndFlush(any());
        assertCode(() -> service.setActive(6L, true), "CONSULT_FEE_EXISTS");
    }

    @Test
    void updatePriceKeepsInactiveSpecialtyAndExcludesSelf() {
        MedicalService s = existing(5L, "Công thức máu", Type.LAB, 3L, true);
        when(catalog.activeSpecialtyOptions()).thenReturn(List.of()); // khoa đã ngừng nhưng không đổi khoa (AC-10)
        service.update(5L, req("Công thức máu", Type.LAB, 3L, 130_000));
        assertThat(s.getPrice()).isEqualByComparingTo(BigDecimal.valueOf(130_000));
        verify(repo).existsActiveName("Công thức máu", "LAB", 3L, 5L);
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

    // ---------- Tab Dịch vụ khác ----------

    @Test
    void listOthersOnlyLabAndSharedConsult() {
        when(repo.findAll()).thenReturn(List.of(
                item(1L, "Phí khám Nhi", Type.CONSULT, 3L, true),
                item(2L, "Phí chỉ định Nhi", Type.DESIGNATION_FEE, 3L, true),
                item(3L, "Phí khám tổng quát", Type.CONSULT, null, true),
                item(4L, "Công thức máu", Type.LAB, null, true),
                item(5L, "Siêu âm", Type.LAB, 3L, false)));
        assertThat(service.list(null, null, null, true)).extracting(ServiceResponse::id)
                .containsExactlyInAnyOrder(3L, 4L, 5L);
        assertThat(service.list(null, null, null, false)).hasSize(5);
    }

    // ---------- Tab Theo chuyên khoa ----------

    @Test
    void bySpecialtyOneRowPerSpecialtyWithNullForMissing() {
        when(catalog.listSpecialties()).thenReturn(List.of(
                specialty(3L, "Nhi", true), specialty(4L, "Da liễu", true),
                specialty(7L, "Ngừng có giá", false), specialty(8L, "Ngừng không giá", false)));
        when(repo.findByTypeInAndActiveTrueAndSpecialtyIdIsNotNull(any())).thenReturn(List.of(
                item(1L, "Phí khám Nhi", Type.CONSULT, 3L, true),
                item(2L, "Phí chỉ định Nhi", Type.DESIGNATION_FEE, 3L, true),
                item(9L, "Phí chỉ định cũ", Type.DESIGNATION_FEE, 7L, true)));

        List<SpecialtyFeeRow> rows = service.bySpecialty();

        // Da liễu → Ngừng có giá → Nhi; khoa đã ngừng không còn giá thì không hiện (AC-04)
        assertThat(rows).extracting(SpecialtyFeeRow::specialtyId).containsExactly(4L, 7L, 3L);
        assertThat(rows.get(0).consultFee()).isNull();
        assertThat(rows.get(0).designationFee()).isNull();
        assertThat(rows.get(1).specialtyActive()).isFalse();
        assertThat(rows.get(1).consultFee()).isNull();
        assertThat(rows.get(1).designationFee()).isEqualByComparingTo(BigDecimal.valueOf(100_000));
        assertThat(rows.get(2).consultFee()).isEqualByComparingTo(BigDecimal.valueOf(100_000));
        assertThat(rows.get(2).designationFee()).isEqualByComparingTo(BigDecimal.valueOf(100_000));
    }

    @Test
    void saveSpecialtyFeesUpdatesExistingPrices() {
        when(catalog.listSpecialties()).thenReturn(List.of(specialty(3L, "Nhi", true)));
        MedicalService consult = current(1L, Type.CONSULT, 3L);
        MedicalService designation = current(2L, Type.DESIGNATION_FEE, 3L);

        SpecialtyFeeRow row = service.saveSpecialtyFees(3L, fees(180_000L, 0L));

        assertThat(consult.getPrice()).isEqualByComparingTo(BigDecimal.valueOf(180_000));
        assertThat(designation.getPrice()).isEqualByComparingTo(BigDecimal.ZERO); // AC-11: 0 khác trống
        assertThat(designation.isActive()).isTrue();
        assertThat(row.consultFee()).isEqualByComparingTo(BigDecimal.valueOf(180_000));
        assertThat(row.designationFee()).isEqualByComparingTo(BigDecimal.ZERO);
        verify(repo).saveAndFlush(consult);
        verify(repo).saveAndFlush(designation);
    }

    @Test
    void saveSpecialtyFeesBlankDeactivatesExisting() {
        when(catalog.listSpecialties()).thenReturn(List.of(specialty(3L, "Nhi", true)));
        MedicalService consult = current(1L, Type.CONSULT, 3L);

        SpecialtyFeeRow row = service.saveSpecialtyFees(3L, fees(null, null));

        assertThat(consult.isActive()).isFalse();
        assertThat(consult.getPrice()).isEqualByComparingTo(BigDecimal.valueOf(100_000)); // ngừng, không xóa (AC-09)
        assertThat(row.consultFee()).isNull();
        assertThat(row.designationFee()).isNull();
        verify(repo, times(1)).saveAndFlush(any()); // phí chỉ định trống + chưa có mục: không làm gì
    }

    @Test
    void saveSpecialtyFeesCreatesItemWithGeneratedName() {
        when(catalog.listSpecialties()).thenReturn(List.of(specialty(3L, "  Nhi  ", true)));

        service.saveSpecialtyFees(3L, fees(150_000L, 90_000L));

        ArgumentCaptor<MedicalService> saved = ArgumentCaptor.forClass(MedicalService.class);
        verify(repo, times(2)).saveAndFlush(saved.capture());
        MedicalService consult = saved.getAllValues().get(0);
        MedicalService designation = saved.getAllValues().get(1);
        assertThat(consult.getName()).isEqualTo("Phí khám Nhi");
        assertThat(consult.getType()).isEqualTo(Type.CONSULT);
        assertThat(consult.getSpecialtyId()).isEqualTo(3L);
        assertThat(consult.isActive()).isTrue();
        assertThat(consult.getPrice()).isEqualByComparingTo(BigDecimal.valueOf(150_000));
        assertThat(designation.getName()).isEqualTo("Phí chỉ định bác sĩ Nhi");
        assertThat(designation.getType()).isEqualTo(Type.DESIGNATION_FEE);
        assertThat(designation.getSpecialtyId()).isEqualTo(3L);
        assertThat(designation.getPrice()).isEqualByComparingTo(BigDecimal.valueOf(90_000));
    }

    @Test
    void saveSpecialtyFeesTruncatesLongGeneratedName() {
        when(catalog.listSpecialties()).thenReturn(List.of(specialty(3L, "K".repeat(300), true)));

        service.saveSpecialtyFees(3L, fees(150_000L, null));

        ArgumentCaptor<MedicalService> saved = ArgumentCaptor.forClass(MedicalService.class);
        verify(repo).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getName()).hasSize(200).startsWith("Phí khám K");
    }

    @Test
    void saveSpecialtyFeesInactiveSpecialtyCannotAddButCanEditOrClear() {
        when(catalog.listSpecialties()).thenReturn(List.of(specialty(7L, "Ngừng", false)));
        MedicalService consult = current(1L, Type.CONSULT, 7L);

        // thêm phí chỉ định mới cho khoa đã ngừng → từ chối, phí khám cũng không bị lưu (AC-07, GĐ-06)
        assertCode(() -> service.saveSpecialtyFees(7L, fees(120_000L, 50_000L)), "SPECIALTY_INVALID");
        verify(repo, never()).saveAndFlush(any());
        assertThat(consult.getPrice()).isEqualByComparingTo(BigDecimal.valueOf(100_000));

        // sửa / để trống mục đã có thì được
        service.saveSpecialtyFees(7L, fees(120_000L, null));
        assertThat(consult.getPrice()).isEqualByComparingTo(BigDecimal.valueOf(120_000));
        service.saveSpecialtyFees(7L, fees(null, null));
        assertThat(consult.isActive()).isFalse();
    }

    @Test
    void saveSpecialtyFeesUnknownSpecialty404() {
        when(catalog.listSpecialties()).thenReturn(List.of(specialty(3L, "Nhi", true)));
        assertCode(() -> service.saveSpecialtyFees(99L, fees(1L, 1L)), "SPECIALTY_NOT_FOUND");
        verify(repo, never()).saveAndFlush(any());
    }

    @Test
    void saveSpecialtyFeesRaceOnEitherIndexMapsToPriceConflict() {
        when(catalog.listSpecialties()).thenReturn(List.of(specialty(3L, "Nhi", true)));
        doThrow(duplicate("uq_service_consult_specialty")).when(repo).saveAndFlush(any());
        assertCode(() -> service.saveSpecialtyFees(3L, fees(1L, null)), "PRICE_CONFLICT");

        reset(repo);
        doThrow(duplicate("uq_service_designation_fee_specialty")).when(repo).saveAndFlush(any());
        assertCode(() -> service.saveSpecialtyFees(3L, fees(null, 1L)), "PRICE_CONFLICT");
    }

    @Test
    void saveSpecialtyFeesOtherIntegrityErrorRethrown() {
        when(catalog.listSpecialties()).thenReturn(List.of(specialty(3L, "Nhi", true)));
        doThrow(duplicate("some_other_constraint")).when(repo).saveAndFlush(any());
        assertThatThrownBy(() -> service.saveSpecialtyFees(3L, fees(1L, null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private static SpecialtyFeeRequest fees(Long consult, Long designation) {
        return new SpecialtyFeeRequest(consult == null ? null : BigDecimal.valueOf(consult),
                designation == null ? null : BigDecimal.valueOf(designation));
    }

    private static SpecialtyResponse specialty(Long id, String name, boolean active) {
        return new SpecialtyResponse(id, name, active, 0, null, List.of(), null, 15);
    }

    private static DataIntegrityViolationException duplicate(String index) {
        return new DataIntegrityViolationException("x",
                new SQLException("duplicate key value violates unique constraint \"" + index + "\""));
    }

    private MedicalService current(Long id, Type type, Long specialtyId) {
        MedicalService s = item(id, "Mục " + id, type, specialtyId, true);
        when(repo.findFirstByTypeAndSpecialtyIdAndActiveTrue(type, specialtyId)).thenReturn(Optional.of(s));
        return s;
    }

    private static MedicalService item(Long id, String name, Type type, Long specialtyId, boolean active) {
        MedicalService s = new MedicalService();
        s.setId(id);
        s.setName(name);
        s.setType(type);
        s.setSpecialtyId(specialtyId);
        s.setPrice(BigDecimal.valueOf(100_000));
        s.setActive(active);
        return s;
    }

    private MedicalService existing(Long id, String name, Type type, Long specialtyId, boolean active) {
        MedicalService s = item(id, name, type, specialtyId, active);
        when(repo.findById(eq(id))).thenReturn(Optional.of(s));
        return s;
    }
}
