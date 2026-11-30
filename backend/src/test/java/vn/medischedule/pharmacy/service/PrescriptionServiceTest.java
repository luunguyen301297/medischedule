package vn.medischedule.pharmacy.service;

import org.junit.jupiter.api.Test;
import vn.medischedule.pharmacy.domain.Drug;
import vn.medischedule.pharmacy.domain.Prescription;
import vn.medischedule.pharmacy.domain.PrescriptionItem;
import vn.medischedule.pharmacy.dto.PharmacyDtos.PrescriptionLine;
import vn.medischedule.pharmacy.dto.PharmacyDtos.PrescriptionView;
import vn.medischedule.pharmacy.repository.PrescriptionRepository;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Đơn thuốc trong hồ sơ khám của bệnh nhân (AC-32, AC-33). */
class PrescriptionServiceTest {

    PrescriptionRepository repo = mock(PrescriptionRepository.class);
    PrescriptionService service = new PrescriptionService(repo);

    @Test
    void draftIsTreatedAsNoPrescription() {
        when(repo.findByAppointmentId(7L)).thenReturn(Optional.of(rx(Prescription.Status.DRAFT)));
        assertThat(service.forAppointment(7L)).isEmpty();
        when(repo.findByAppointmentId(8L)).thenReturn(Optional.empty());
        assertThat(service.forAppointment(8L)).isEmpty();
    }

    @Test
    void approvedSubstituteReplacesDrugPendingAndRejectedKeepOriginal() {
        Prescription p = rx(Prescription.Status.DISPENSED);
        when(repo.findByAppointmentId(7L)).thenReturn(Optional.of(p));
        Drug amox = drug("Amoxicillin 500mg");
        Drug moxi = drug("Moxilen 500mg");
        when(repo.findItems(1L)).thenReturn(List.of(
                item(amox, moxi, PrescriptionItem.SubstituteStatus.APPROVED),
                item(amox, moxi, PrescriptionItem.SubstituteStatus.PENDING),
                item(amox, moxi, PrescriptionItem.SubstituteStatus.REJECTED),
                item(amox, null, null)));

        PrescriptionView v = service.forAppointment(7L).orElseThrow();

        assertThat(v.status()).isEqualTo("DISPENSED");
        assertThat(v.items()).extracting(PrescriptionLine::drugName, PrescriptionLine::substituted).containsExactly(
                tuple("Moxilen 500mg", true), tuple("Amoxicillin 500mg", false),
                tuple("Amoxicillin 500mg", false), tuple("Amoxicillin 500mg", false));
    }

    private static Prescription rx(Prescription.Status status) {
        Prescription p = new Prescription();
        p.setId(1L);
        p.setAppointmentId(7L);
        p.setStatus(status);
        return p;
    }

    private static Drug drug(String name) {
        Drug d = new Drug();
        d.setName(name);
        d.setActiveIngredient("Amoxicillin");
        d.setUnit("Viên nang");
        return d;
    }

    private static PrescriptionItem item(Drug drug, Drug sub, PrescriptionItem.SubstituteStatus st) {
        PrescriptionItem i = new PrescriptionItem();
        i.setDrug(drug);
        i.setSubstituteDrug(sub);
        i.setSubstituteStatus(st);
        i.setDosage("Sáng 1, tối 1");
        i.setDays((short) 7);
        i.setQuantity(14);
        return i;
    }
}
