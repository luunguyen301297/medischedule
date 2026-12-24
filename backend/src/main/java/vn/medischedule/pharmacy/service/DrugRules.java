package vn.medischedule.pharmacy.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import vn.medischedule.pharmacy.domain.Drug;
import vn.medischedule.pharmacy.domain.PrescriptionItem;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.IntakeSuggestion;
import vn.medischedule.pharmacy.dto.DoctorPrescriptionDtos.SafetyWarning;
import vn.medischedule.pharmacy.dto.Intake;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static vn.medischedule.pharmacy.service.DoctorPrescriptionService.normalize;

/**
 * Quy tắc cố định khi kê đơn, đọc từ resources/pharmacy/drug-rules.json: tương tác, dị ứng chéo cùng nhóm, liều tối đa
 * người lớn, gợi ý cách uống. Nội dung file cần dược sĩ / bác sĩ duyệt.
 */
@Component
public class DrugRules {

    record Interaction(String a, String b, String message) {}

    record AllergyGroup(String label, List<String> aliases) {}

    record Timing(List<String> ingredients, Intake.MealRelation relation, int minutes, List<Intake.Slot> slots) {}

    record Data(Map<String, List<String>> groups, Map<String, AllergyGroup> allergyGroups,
                List<List<String>> crossAllergy, List<Interaction> interactions, Map<String, Integer> maxDailyMg,
                List<Timing> timing) {}

    /** Thuốc bệnh nhân còn đang dùng từ đơn trước. */
    public record Taken(String name, String ingredient) {}

    /** "500mg", "1 g", "1.000mg"; không khớp nồng độ kiểu "5mg/ml". */
    private static final Pattern STRENGTH = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(mg|g)\\b(?!\\s*/)");
    private static final Pattern SOLID_UNIT = Pattern.compile("\\b(vien|goi|ong uong)\\b");

    private final Data data;

    public DrugRules() {
        try (InputStream in = new ClassPathResource("pharmacy/drug-rules.json").getInputStream()) {
            data = new ObjectMapper().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .readValue(in, Data.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Không đọc được pharmacy/drug-rules.json", e);
        }
        // Sai tên nhóm thì quy tắc im lặng không chạy: chặn ngay lúc khởi động
        for (Interaction i : data.interactions()) {
            requireGroup(i.a());
            requireGroup(i.b());
        }
        data.allergyGroups().keySet().forEach(this::requireGroup);
        data.crossAllergy().forEach(pair -> pair.forEach(this::requireGroup));
    }

    private void requireGroup(String g) {
        if (!data.groups().containsKey(g)) throw new IllegalStateException("drug-rules.json thiếu nhóm thuốc " + g);
    }

    /** Cảnh báo ngoài dị ứng so chữ và trùng hoạt chất trong đơn. {@code adult} = false thì bỏ kiểm liều người lớn. */
    List<SafetyWarning> check(List<PrescriptionItem> items, String allergyNote, List<Taken> taken, boolean adult) {
        List<SafetyWarning> out = new ArrayList<>();
        for (PrescriptionItem i : items) crossAllergy(i.getDrug(), allergyNote, out);
        for (int x = 0; x < items.size(); x++) {
            Drug d = items.get(x).getDrug();
            for (int y = x + 1; y < items.size(); y++) {
                Drug o = items.get(y).getDrug();
                String shared = shared(d.getActiveIngredient(), o.getActiveIngredient());
                // Hoạt chất ghi giống hệt nhau đã có checkSafety báo
                if (shared != null && !normalize(d.getActiveIngredient()).equals(normalize(o.getActiveIngredient()))) {
                    out.add(warning("DUPLICATE_INGREDIENT", d, d.getName() + " và " + o.getName() + " cùng chứa " + shared));
                }
                interact(d, o.getName(), o.getActiveIngredient(), "", out);
            }
            for (Taken t : taken) {
                String suffix = " (đang dùng từ đơn trước)";
                String shared = shared(d.getActiveIngredient(), t.ingredient());
                if (shared != null) {
                    out.add(warning("DUPLICATE_INGREDIENT", d, d.getName() + " trùng hoạt chất " + shared + " với "
                            + t.name() + suffix));
                }
                interact(d, t.name(), t.ingredient(), suffix, out);
            }
        }
        if (adult) overdose(items, out);
        return out;
    }

    IntakeSuggestion suggest(String ingredient) {
        for (Timing t : data.timing()) {
            if (t.ingredients().stream().anyMatch(i -> has(ingredient, i))) {
                return new IntakeSuggestion(t.relation(), t.minutes(), t.slots() == null ? List.of() : t.slots());
            }
        }
        return null;
    }

    private void crossAllergy(Drug d, String note, List<SafetyWarning> out) {
        if (note == null || note.isBlank()) return;
        // Đã trúng so chữ (cảnh báo ALLERGY có sẵn) thì không nhắc lại
        if (!DoctorPrescriptionService.allergyWarnings(d, note).isEmpty()) return;
        for (var e : data.allergyGroups().entrySet()) {
            String group = e.getKey();
            boolean noted = e.getValue().aliases().stream().anyMatch(a -> has(note, a)) || inGroup(note, group);
            if (!noted) continue;
            boolean sameGroup = inGroup(d.getActiveIngredient(), group);
            boolean cross = !sameGroup && data.crossAllergy().stream().anyMatch(p -> p.contains(group)
                    && inGroup(d.getActiveIngredient(), p.get(0).equals(group) ? p.get(1) : p.get(0)));
            if (sameGroup || cross) {
                out.add(warning("ALLERGY", d, d.getName() + (sameGroup ? " cùng nhóm " : " có thể dị ứng chéo với nhóm ")
                        + e.getValue().label() + "; bệnh nhân ghi dị ứng \"" + note.trim() + "\""));
                return;
            }
        }
    }

    private void interact(Drug d, String otherName, String otherIngredient, String suffix, List<SafetyWarning> out) {
        if (same(d.getActiveIngredient(), otherIngredient)) return; // đã báo trùng hoạt chất
        for (Interaction r : data.interactions()) {
            if ((inGroup(d.getActiveIngredient(), r.a()) && inGroup(otherIngredient, r.b()))
                    || (inGroup(d.getActiveIngredient(), r.b()) && inGroup(otherIngredient, r.a()))) {
                out.add(warning("INTERACTION", d, "Tương tác " + d.getName() + " + " + otherName + suffix + ": "
                        + r.message()));
            }
        }
    }

    private void overdose(List<PrescriptionItem> items, List<SafetyWarning> out) {
        Map<String, Double> perDay = new LinkedHashMap<>();
        Map<String, Drug> first = new LinkedHashMap<>();
        for (PrescriptionItem i : items) {
            Double mg = strengthMg(i.getDrug());
            if (mg == null || i.getDays() < 1) continue;
            data.maxDailyMg().keySet().stream().filter(k -> has(i.getDrug().getActiveIngredient(), k)).findFirst()
                    .ifPresent(k -> {
                        perDay.merge(k, mg * i.getQuantity() / i.getDays(), Double::sum);
                        first.putIfAbsent(k, i.getDrug());
                    });
        }
        perDay.forEach((k, mg) -> {
            int max = data.maxDailyMg().get(k);
            if (mg > max) {
                Drug d = first.get(k);
                out.add(warning("OVERDOSE", d, "Quá liều " + d.getActiveIngredient() + ": khoảng " + Math.round(mg)
                        + " mg mỗi ngày, tối đa người lớn " + max + " mg"));
            }
        });
    }

    /** Hàm lượng mỗi viên / gói; null khi thuốc phối hợp, dạng lỏng hoặc tên không có đúng một hàm lượng. */
    static Double strengthMg(Drug d) {
        if (d.getActiveIngredient() == null || d.getActiveIngredient().matches(".*[+,;/&].*")
                || !SOLID_UNIT.matcher(normalize(d.getUnit())).find()) return null;
        Matcher m = STRENGTH.matcher(normalize(d.getName()));
        if (!m.find()) return null;
        String raw = m.group(1);
        boolean gram = m.group(2).equals("g");
        if (m.find()) return null;
        // "1.000mg" là một nghìn, "2.5mg" là hai phẩy năm
        double v = raw.matches("\\d+[.,]\\d{3}") && !gram
                ? Double.parseDouble(raw.replaceAll("[.,]", "")) : Double.parseDouble(raw.replace(',', '.'));
        return gram ? v * 1000 : v;
    }

    private boolean inGroup(String text, String group) {
        return data.groups().get(group).stream().anyMatch(m -> has(text, m));
    }

    /** {@code term} có trong {@code text}, tính từ đầu một từ: "omeprazol" khớp "Omeprazole", không khớp "Esomeprazol". */
    private static boolean has(String text, String term) {
        String t = normalize(text);
        // Từ ngắn (sat, kem) phải khớp trọn từ: tránh "sat" khớp "satriptan"
        String end = term.length() <= 4 ? "(?![a-z0-9])" : "";
        return Pattern.compile("(?<![a-z0-9])" + Pattern.quote(term) + end).matcher(t).find();
    }

    private static Set<String> parts(String ingredient) {
        return new TreeSet<>(List.of(normalize(ingredient).split("\\s*[+,;/&]\\s*")));
    }

    private static boolean same(String a, String b) {
        return parts(a).equals(parts(b));
    }

    /** Hoạt chất chung của hai thuốc, kể cả thuốc phối hợp; null khi không có. */
    private static String shared(String a, String b) {
        Set<String> s = parts(a);
        s.retainAll(parts(b));
        s.remove("");
        return s.isEmpty() ? null : String.join(", ", s);
    }

    private static SafetyWarning warning(String type, Drug d, String message) {
        return new SafetyWarning(type, d.getId(), d.getName(), d.getActiveIngredient(), message);
    }
}
