package vn.medischedule.pharmacy.service;

import org.junit.jupiter.api.Test;
import vn.medischedule.pharmacy.domain.Drug;
import vn.medischedule.pharmacy.domain.PrescriptionItem;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.SafetyWarning;
import vn.medischedule.pharmacy.dto.Intake;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DrugRulesTest {

    private final DrugRules rules = new DrugRules();
    private long id = 1;

    @Test
    void interactionInOrderEitherWayRound() {
        assertThat(check(null, item("Ibuprofen 400mg", "Ibuprofen", 10, 5), item("Warfarin 5mg", "Warfarin", 5, 5)))
                .singleElement().satisfies(w -> {
                    assertThat(w.type()).isEqualTo("INTERACTION");
                    assertThat(w.message()).contains("Ibuprofen 400mg", "Warfarin 5mg", "chảy máu");
                });
        assertThat(check(null, item("Warfarin 5mg", "Warfarin", 5, 5), item("Ibuprofen 400mg", "Ibuprofen", 10, 5)))
                .hasSize(1);
        assertThat(check(null, item("Loratadin 10mg", "Loratadin", 5, 5), item("Paracetamol 500mg", "Paracetamol", 10, 5)))
                .isEmpty();
    }

    @Test
    void currentMedicationInteractsOrDuplicates() {
        var taken = List.of(new DrugRules.Taken("Warfarin 5mg", "Warfarin"), new DrugRules.Taken("Hapacol", "Paracetamol"));
        var out = rules.check(List.of(item("Ibuprofen 400mg", "Ibuprofen", 10, 5),
                item("Paracetamol 500mg", "Paracetamol", 10, 5)), null, taken, true);
        assertThat(out).extracting(SafetyWarning::type).containsExactlyInAnyOrder("INTERACTION", "DUPLICATE_INGREDIENT");
        assertThat(out).allSatisfy(w -> assertThat(w.message()).contains("đang dùng từ đơn trước"));
    }

    @Test
    void combinationDrugSharingIngredientIsDuplicate() {
        PrescriptionItem combo = item("Panactol Codein", "Paracetamol + Codein phosphat", 10, 5);
        assertThat(check(null, combo, item("Paracetamol 500mg", "Paracetamol", 10, 5))).singleElement()
                .satisfies(w -> assertThat(w.type()).isEqualTo("DUPLICATE_INGREDIENT"));
        assertThat(check(null, item("Kaleorid 600mg", "Kali clorid", 5, 5), item("Aldactone 25mg", "Spironolacton", 5, 5)))
                .singleElement().satisfies(w -> assertThat(w.message()).contains("tăng kali"));
    }

    @Test
    void allergyGroupsAndCrossAllergy() {
        PrescriptionItem amox = item("Amoxicillin 500mg", "Amoxicillin", 15, 5);
        assertThat(check("Dị ứng Penicillin (nổi mề đay)", amox)).singleElement()
                .satisfies(w -> assertThat(w.message()).contains("cùng nhóm Penicillin"));
        assertThat(check("dị ứng ampicillin", amox)).hasSize(1);
        assertThat(check("Penicillin", item("Cefuroxim 500mg", "Cefuroxim", 10, 5))).singleElement()
                .satisfies(w -> assertThat(w.message()).contains("dị ứng chéo"));
        // Trúng so chữ thì checkSafety đã báo, không báo hai lần
        assertThat(check("Amoxicillin", amox)).isEmpty();
        assertThat(check("hải sản", amox)).isEmpty();
    }

    @Test
    void overdoseSumsSameIngredientAndSkipsChildren() {
        PrescriptionItem a = item("Hapacol 500", "Paracetamol", 30, 5);
        PrescriptionItem b = item("Paracetamol 500mg", "Paracetamol", 25, 5);
        PrescriptionItem c = item("Efferalgan 500mg", "Paracetamol", 20, 5);
        assertThat(check(null, b)).isEmpty();
        assertThat(check(null, a)).as("tên không ghi mg thì không đoán").isEmpty();
        assertThat(check(null, b, c)).filteredOn(w -> w.type().equals("OVERDOSE")).singleElement()
                .satisfies(w -> assertThat(w.message()).contains("4500", "4000"));
        assertThat(rules.check(List.of(b, c), null, List.of(), false)).isEmpty();
    }

    @Test
    void strengthReadsOnlyUnambiguousSolidForms() {
        assertThat(DrugRules.strengthMg(drug("Metformin 1.000mg", "Metformin", "Viên"))).isEqualTo(1000);
        assertThat(DrugRules.strengthMg(drug("Warfarin 2.5mg", "Warfarin", "Viên nén"))).isEqualTo(2.5);
        assertThat(DrugRules.strengthMg(drug("Paracetamol 1g", "Paracetamol", "gói"))).isEqualTo(1000);
        assertThat(DrugRules.strengthMg(drug("Ibuprofen 100mg/5ml", "Ibuprofen", "Chai"))).isNull();
        assertThat(DrugRules.strengthMg(drug("Augmentin 875mg", "Amoxicillin + Acid clavulanic", "Viên"))).isNull();
    }

    @Test
    void suggestsMealTiming() {
        assertThat(rules.suggest("Omeprazole")).satisfies(s -> {
            assertThat(s.relation()).isEqualTo(Intake.MealRelation.BEFORE_MEAL);
            assertThat(s.minutes()).isEqualTo(30);
        });
        assertThat(rules.suggest("Loratadin")).isNull();
        assertThat(Intake.of("EVENING,MORNING", "BEFORE_MEAL", (short) 30).text()).isEqualTo("Sáng, tối · trước ăn 30 phút");
    }

    private List<SafetyWarning> check(String allergy, PrescriptionItem... items) {
        return rules.check(List.of(items), allergy, List.of(), true);
    }

    private PrescriptionItem item(String name, String ingredient, int quantity, int days) {
        PrescriptionItem i = new PrescriptionItem();
        i.setDrug(drug(name, ingredient, "Viên nén"));
        i.setQuantity(quantity);
        i.setDays((short) days);
        return i;
    }

    private Drug drug(String name, String ingredient, String unit) {
        Drug d = new Drug();
        d.setId(id++);
        d.setName(name);
        d.setActiveIngredient(ingredient);
        d.setUnit(unit);
        return d;
    }
}
