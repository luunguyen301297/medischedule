package vn.medischedule.billing.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.medischedule.billing.domain.Invoice;
import vn.medischedule.billing.domain.InvoiceItem;
import vn.medischedule.billing.domain.MedicalService;
import vn.medischedule.billing.dto.CheckoutDtos.AppointmentBillingStatus;
import vn.medischedule.billing.dto.CheckoutDtos.BillingLinePreview;
import vn.medischedule.billing.dto.CheckoutDtos.BillingSummary;
import vn.medischedule.billing.dto.CheckoutDtos.CheckoutItemRequest;
import vn.medischedule.billing.dto.CheckoutDtos.CheckoutPreview;
import vn.medischedule.billing.dto.CheckoutDtos.CheckoutQueueResponse;
import vn.medischedule.billing.dto.CheckoutDtos.CheckoutQueueRow;
import vn.medischedule.billing.dto.CheckoutDtos.CheckoutRequest;
import vn.medischedule.billing.dto.CheckoutDtos.InvoiceDetail;
import vn.medischedule.billing.dto.CheckoutDtos.InvoiceItemDto;
import vn.medischedule.billing.dto.CheckoutDtos.PaidInvoiceLite;
import vn.medischedule.billing.dto.CheckoutDtos.RefundRequest;
import vn.medischedule.billing.dto.CheckoutDtos.ServiceOption;
import vn.medischedule.billing.repository.InvoiceItemRepository;
import vn.medischedule.billing.repository.InvoiceRepository;
import vn.medischedule.billing.repository.MedicalServiceRepository;
import vn.medischedule.common.exception.ApiException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Nghiệp vụ Check-out, Thanh toán & Xuất hóa đơn tại quầy lễ tân.
 * Thu phí khám, phụ phí chỉ định và cận lâm sàng (CLS) trong mọi trạng thái lượt khám; tiền thuốc thu riêng ở quầy Dược.
 */
@Service
@Transactional
public class CheckoutBillingService {

    private static final DateTimeFormatter COMPACT_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final ZoneId CLINIC_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final InvoiceRepository invoices;
    private final InvoiceItemRepository invoiceItems;
    private final MedicalServiceRepository services;
    private final Clock clock;

    @Autowired
    public CheckoutBillingService(InvoiceRepository invoices,
                                  InvoiceItemRepository invoiceItems,
                                  MedicalServiceRepository services) {
        this(invoices, invoiceItems, services, Clock.system(CLINIC_ZONE));
    }

    CheckoutBillingService(InvoiceRepository invoices,
                           InvoiceItemRepository invoiceItems,
                           MedicalServiceRepository services,
                           Clock clock) {
        this.invoices = invoices;
        this.invoiceItems = invoiceItems;
        this.services = services;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public CheckoutQueueResponse queue(LocalDate date, AppointmentBillingStatus filterStatus, String q) {
        LocalDate targetDate = date != null ? date : LocalDate.now(clock);
        List<Object[]> rawRows = invoices.findCheckoutAppointmentsByDate(targetDate);
        if (rawRows.isEmpty()) {
            return new CheckoutQueueResponse(
                    targetDate,
                    new BillingSummary(0, 0, 0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                    List.of());
        }

        List<Long> appointmentIds = rawRows.stream().map(r -> toLong(r[0])).toList();

        // Nạp bảng giá CONSULT & DESIGNATION_FEE đang áp dụng theo chuyên khoa
        Map<Long, MedicalService> consultBySpec = new HashMap<>();
        Map<Long, MedicalService> designationBySpec = new HashMap<>();
        for (MedicalService s : services.findByTypeInAndActiveTrueAndSpecialtyIdIsNotNull(
                List.of(MedicalService.Type.CONSULT, MedicalService.Type.DESIGNATION_FEE))) {
            if (s.getType() == MedicalService.Type.CONSULT) {
                consultBySpec.putIfAbsent(s.getSpecialtyId(), s);
            } else if (s.getType() == MedicalService.Type.DESIGNATION_FEE) {
                designationBySpec.putIfAbsent(s.getSpecialtyId(), s);
            }
        }

        // Nạp CLS chưa hủy theo appointmentId
        Map<Long, Map<Long, Integer>> labQtyByAppt = new HashMap<>();
        Map<Long, BigDecimal> labPriceByService = new HashMap<>();
        for (Object[] lo : invoices.findBillableLabOrdersByAppointmentIds(appointmentIds)) {
            Long apptId = toLong(lo[0]);
            Long svcId = toLong(lo[1]);
            BigDecimal price = toBigDecimal(lo[2]);
            labQtyByAppt.computeIfAbsent(apptId, k -> new LinkedHashMap<>())
                    .merge(svcId, 1, Integer::sum);
            labPriceByService.putIfAbsent(svcId, price);
        }

        // Nạp hóa đơn và dòng hóa đơn đã tạo cho các lượt khám trong ngày
        List<Invoice> allInvoices = invoices.findByAppointmentIdInOrderByIdDesc(appointmentIds);
        Map<Long, List<Invoice>> invoicesByAppt = new HashMap<>();
        List<Long> paidInvoiceIds = new ArrayList<>();
        for (Invoice inv : allInvoices) {
            invoicesByAppt.computeIfAbsent(inv.getAppointmentId(), k -> new ArrayList<>()).add(inv);
            if (inv.getStatus() == Invoice.Status.PAID) {
                paidInvoiceIds.add(inv.getId());
            }
        }

        Map<Long, Map<Long, Integer>> paidQtyByAppt = new HashMap<>();
        if (!paidInvoiceIds.isEmpty()) {
            Map<Long, Long> invToAppt = new HashMap<>();
            for (Invoice inv : allInvoices) {
                invToAppt.put(inv.getId(), inv.getAppointmentId());
            }
            for (InvoiceItem item : invoiceItems.findByInvoiceIdInOrderByIdAsc(paidInvoiceIds)) {
                if (item.getService() == null) continue;
                Long apptId = invToAppt.get(item.getInvoice().getId());
                if (apptId != null) {
                    paidQtyByAppt.computeIfAbsent(apptId, k -> new HashMap<>())
                            .merge(item.getService().getId(), item.getQuantity(), Integer::sum);
                }
            }
        }

        BigDecimal totalRevenue = BigDecimal.ZERO;
        BigDecimal cashRevenue = BigDecimal.ZERO;
        BigDecimal qrRevenue = BigDecimal.ZERO;
        BigDecimal cardRevenue = BigDecimal.ZERO;
        int unpaidCount = 0;
        int paidCount = 0;

        String keyword = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        List<CheckoutQueueRow> result = new ArrayList<>();

        for (Object[] r : rawRows) {
            Long apptId = toLong(r[0]);
            String bookingCode = toStr(r[1]);
            LocalDate visitDate = toLocalDate(r[2]);
            String workShiftName = toStr(r[3]);
            Integer queueNumber = toInt(r[4]);
            String apptStatus = toStr(r[5]);
            Long patientId = toLong(r[6]);
            String patientCode = toStr(r[7]);
            String patientName = toStr(r[8]);
            String phone = toStr(r[9]);
            String doctorName = toStr(r[10]);
            Long specialtyId = toLong(r[11]);
            String specialtyName = toStr(r[12]);
            String roomName = toStr(r[13]);
            boolean designated = toBoolean(r[14]);

            // Tính phần tạm tính còn lại chưa thu
            Map<Long, Integer> alreadyPaid = paidQtyByAppt.getOrDefault(apptId, Map.of());
            BigDecimal remaining = BigDecimal.ZERO;

            if (specialtyId != null) {
                MedicalService consult = consultBySpec.get(specialtyId);
                if (consult != null && alreadyPaid.getOrDefault(consult.getId(), 0) < 1) {
                    remaining = remaining.add(consult.getPrice());
                }
                if (designated) {
                    MedicalService desig = designationBySpec.get(specialtyId);
                    if (desig != null && alreadyPaid.getOrDefault(desig.getId(), 0) < 1) {
                        remaining = remaining.add(desig.getPrice());
                    }
                }
            }

            Map<Long, Integer> labQty = labQtyByAppt.getOrDefault(apptId, Map.of());
            for (Map.Entry<Long, Integer> e : labQty.entrySet()) {
                int unpaidQty = Math.max(0, e.getValue() - alreadyPaid.getOrDefault(e.getKey(), 0));
                if (unpaidQty > 0) {
                    BigDecimal unit = labPriceByService.getOrDefault(e.getKey(), BigDecimal.ZERO);
                    remaining = remaining.add(unit.multiply(BigDecimal.valueOf(unpaidQty)));
                }
            }

            List<Invoice> apptInvoices = invoicesByAppt.getOrDefault(apptId, List.of());
            BigDecimal paidTotal = BigDecimal.ZERO;
            int paidInvCount = 0;
            int refundedInvCount = 0;
            for (Invoice inv : apptInvoices) {
                if (inv.getStatus() == Invoice.Status.PAID) {
                    BigDecimal payable = payableOf(inv);
                    paidTotal = paidTotal.add(payable);
                    paidInvCount++;
                    totalRevenue = totalRevenue.add(payable);
                    if (inv.getPaymentMethod() == Invoice.PaymentMethod.CASH) {
                        cashRevenue = cashRevenue.add(payable);
                    } else if (inv.getPaymentMethod() == Invoice.PaymentMethod.QR) {
                        qrRevenue = qrRevenue.add(payable);
                    } else if (inv.getPaymentMethod() == Invoice.PaymentMethod.CARD) {
                        cardRevenue = cardRevenue.add(payable);
                    }
                } else if (inv.getStatus() == Invoice.Status.REFUNDED) {
                    refundedInvCount++;
                }
            }

            AppointmentBillingStatus billingStatus;
            if (paidInvCount > 0 && remaining.compareTo(BigDecimal.ZERO) > 0) {
                billingStatus = AppointmentBillingStatus.PARTIAL;
                unpaidCount++;
            } else if (paidInvCount > 0) {
                billingStatus = AppointmentBillingStatus.PAID;
                paidCount++;
            } else if (refundedInvCount > 0) {
                billingStatus = AppointmentBillingStatus.REFUNDED;
                unpaidCount++;
            } else {
                billingStatus = AppointmentBillingStatus.NONE;
                unpaidCount++;
            }

            Invoice latest = apptInvoices.isEmpty() ? null : apptInvoices.get(0);

            // Lọc theo trạng thái & từ khóa tìm kiếm (sau khi đã cộng tổng thống kê ngày)
            if (filterStatus != null && billingStatus != filterStatus) {
                continue;
            }
            if (!keyword.isEmpty()) {
                boolean matched = containsIgnoreCase(bookingCode, keyword)
                        || containsIgnoreCase(patientName, keyword)
                        || containsIgnoreCase(phone, keyword)
                        || containsIgnoreCase(patientCode, keyword)
                        || containsIgnoreCase(doctorName, keyword)
                        || (latest != null && containsIgnoreCase(latest.getInvoiceNo(), keyword));
                if (!matched) continue;
            }

            result.add(new CheckoutQueueRow(
                    apptId,
                    bookingCode,
                    visitDate,
                    workShiftName,
                    queueNumber,
                    apptStatus,
                    patientId,
                    patientCode,
                    patientName,
                    phone,
                    doctorName,
                    specialtyId,
                    specialtyName,
                    roomName,
                    designated,
                    remaining,
                    paidTotal,
                    apptInvoices.size(),
                    latest != null ? latest.getId() : null,
                    latest != null ? latest.getInvoiceNo() : null,
                    billingStatus));
        }

        BillingSummary summary = new BillingSummary(
                rawRows.size(), unpaidCount, paidCount,
                totalRevenue, cashRevenue, qrRevenue, cardRevenue);
        return new CheckoutQueueResponse(targetDate, summary, result);
    }

    @Transactional(readOnly = true)
    public CheckoutPreview preview(Long appointmentId) {
        Object[] ctx = requireAppointmentContext(appointmentId);

        Long apptId = toLong(ctx[0]);
        String bookingCode = toStr(ctx[1]);
        LocalDate visitDate = toLocalDate(ctx[2]);
        String workShiftName = toStr(ctx[3]);
        Integer queueNumber = toInt(ctx[4]);
        String apptStatus = toStr(ctx[5]);
        Long patientId = toLong(ctx[6]);
        String patientCode = toStr(ctx[7]);
        String patientName = toStr(ctx[8]);
        String phone = toStr(ctx[9]);
        String address = toStr(ctx[10]);
        String bhytNumber = toStr(ctx[11]);
        LocalDate bhytValidTo = toLocalDate(ctx[12]);
        Integer bhytRate = toInt(ctx[13]);
        String doctorName = toStr(ctx[14]);
        Long specialtyId = toLong(ctx[15]);
        String specialtyName = toStr(ctx[16]);
        String roomName = toStr(ctx[17]);
        boolean designated = toBoolean(ctx[18]);

        List<Invoice> existingInvoices = invoices.findByAppointmentIdOrderByIdDesc(apptId);
        Map<Long, Integer> paidServiceQty = new HashMap<>();
        List<Long> paidIds = existingInvoices.stream()
                .filter(i -> i.getStatus() == Invoice.Status.PAID)
                .map(Invoice::getId)
                .toList();
        if (!paidIds.isEmpty()) {
            for (InvoiceItem item : invoiceItems.findByInvoiceIdInOrderByIdAsc(paidIds)) {
                if (item.getService() != null) {
                    paidServiceQty.merge(item.getService().getId(), item.getQuantity(), Integer::sum);
                }
            }
        }

        List<BillingLinePreview> unpaidItems = new ArrayList<>();

        // 1. Phí khám chuyên khoa
        if (specialtyId != null) {
            services.findFirstByTypeAndSpecialtyIdAndActiveTrue(MedicalService.Type.CONSULT, specialtyId)
                    .ifPresent(consult -> {
                        if (paidServiceQty.getOrDefault(consult.getId(), 0) < 1) {
                            unpaidItems.add(new BillingLinePreview(
                                    consult.getId(), consult.getName(), consult.getType(),
                                    1, consult.getPrice(), consult.getPrice(), "AUTO_CONSULT"));
                        }
                    });
            // 2. Phụ phí chỉ định bác sĩ
            if (designated) {
                services.findFirstByTypeAndSpecialtyIdAndActiveTrue(MedicalService.Type.DESIGNATION_FEE, specialtyId)
                        .ifPresent(desig -> {
                            if (paidServiceQty.getOrDefault(desig.getId(), 0) < 1) {
                                unpaidItems.add(new BillingLinePreview(
                                        desig.getId(), desig.getName(), desig.getType(),
                                        1, desig.getPrice(), desig.getPrice(), "AUTO_DESIGNATION"));
                            }
                        });
            }
        }

        // 3. Cận lâm sàng chưa hủy (gộp theo serviceId)
        Map<Long, LabAgg> labMap = new LinkedHashMap<>();
        for (Object[] lo : invoices.findBillableLabOrders(apptId)) {
            Long svcId = toLong(lo[0]);
            String svcName = toStr(lo[1]);
            BigDecimal price = toBigDecimal(lo[2]);
            labMap.compute(svcId, (k, v) -> v == null ? new LabAgg(svcId, svcName, price, 1)
                    : new LabAgg(svcId, svcName, price, v.qty + 1));
        }
        for (LabAgg agg : labMap.values()) {
            int remainingQty = Math.max(0, agg.qty - paidServiceQty.getOrDefault(agg.serviceId, 0));
            if (remainingQty > 0) {
                unpaidItems.add(new BillingLinePreview(
                        agg.serviceId, agg.name, MedicalService.Type.LAB,
                        remainingQty, agg.price, agg.price.multiply(BigDecimal.valueOf(remainingQty)), "AUTO_LAB"));
            }
        }

        BigDecimal suggestedTotal = unpaidItems.stream()
                .map(BillingLinePreview::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // BHYT chỉ áp dụng cho chi phí cận lâm sàng (LAB), không áp dụng cho phí khám (CONSULT) và phụ phí chỉ định (DESIGNATION_FEE)
        BigDecimal bhytEligibleTotal = unpaidItems.stream()
                .filter(item -> item.serviceType() == MedicalService.Type.LAB)
                .map(BillingLinePreview::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        LocalDate today = LocalDate.now(clock);
        boolean bhytActive = bhytNumber != null && !bhytNumber.isBlank()
                && bhytRate != null && bhytRate > 0
                && (bhytValidTo == null || !bhytValidTo.isBefore(today));

        BigDecimal suggestedInsurance = bhytActive && bhytEligibleTotal.signum() > 0
                ? bhytEligibleTotal.multiply(BigDecimal.valueOf(bhytRate))
                        .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        List<PaidInvoiceLite> invoiceLites = existingInvoices.stream()
                .map(inv -> new PaidInvoiceLite(
                        inv.getId(), inv.getInvoiceNo(), inv.getEinvoiceCode(),
                        inv.getTotal(), inv.getInsuranceAmount(), inv.getDiscountAmount(),
                        payableOf(inv), inv.getPaymentMethod(), inv.getStatus(), inv.getPaidAt()))
                .toList();

        List<ServiceOption> activeServices = services.findAll().stream()
                .filter(MedicalService::isActive)
                .sorted(Comparator.comparing(MedicalService::getType).thenComparing(MedicalService::getName))
                .map(s -> new ServiceOption(s.getId(), s.getName(), s.getType(), s.getSpecialtyId(), s.getPrice()))
                .toList();

        return new CheckoutPreview(
                apptId, bookingCode, visitDate, workShiftName, queueNumber, apptStatus,
                patientId, patientCode, patientName, phone, address,
                bhytNumber, bhytValidTo, bhytRate, bhytActive,
                doctorName, specialtyId, specialtyName, roomName, designated,
                unpaidItems, invoiceLites, suggestedTotal, suggestedInsurance, activeServices);
    }

    public InvoiceDetail checkout(Long appointmentId, Long cashierUserId, CheckoutRequest req) {
        Object[] ctx = requireAppointmentContext(appointmentId);
        String apptStatus = toStr(ctx[5]);
        if (!"CHECKED_IN".equals(apptStatus) && !"IN_PROGRESS".equals(apptStatus) && !"DONE".equals(apptStatus)) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_CHECKED_IN",
                    "Bệnh nhân chưa check-in, không thể thu phí");
        }
        Long patientId = toLong(ctx[6]);

        String txnId = req.gatewayTxnId() == null || req.gatewayTxnId().isBlank() ? null : req.gatewayTxnId().trim();
        if (txnId != null && invoices.existsByGatewayTxnId(txnId)) {
            throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_GATEWAY_TXN",
                    "Mã giao dịch thanh toán này đã được ghi nhận ở hóa đơn khác");
        }

        // Gộp trùng serviceId trong request nếu có và xác thực bảng giá
        Map<Long, Integer> qtyByServiceId = new LinkedHashMap<>();
        for (CheckoutItemRequest item : req.items()) {
            qtyByServiceId.merge(item.serviceId(), item.quantity(), Integer::sum);
        }

        List<MedicalService> loadedServices = services.findAllById(qtyByServiceId.keySet());
        Map<Long, MedicalService> serviceMap = new HashMap<>();
        for (MedicalService s : loadedServices) {
            serviceMap.put(s.getId(), s);
        }

        BigDecimal total = BigDecimal.ZERO;
        List<InvoiceItem> itemsToSave = new ArrayList<>();
        for (Map.Entry<Long, Integer> e : qtyByServiceId.entrySet()) {
            MedicalService svc = serviceMap.get(e.getKey());
            if (svc == null) {
                throw ApiException.badRequest("SERVICE_NOT_FOUND", "Dịch vụ #" + e.getKey() + " không tồn tại trong bảng giá");
            }
            int qty = e.getValue();
            BigDecimal amount = svc.getPrice().multiply(BigDecimal.valueOf(qty));
            total = total.add(amount);

            InvoiceItem item = new InvoiceItem();
            item.setService(svc);
            item.setQuantity(qty);
            item.setUnitPrice(svc.getPrice());
            item.setAmount(amount);
            itemsToSave.add(item);
        }

        BigDecimal insurance = req.insuranceAmount() != null ? req.insuranceAmount() : BigDecimal.ZERO;
        BigDecimal discount = req.discountAmount() != null ? req.discountAmount() : BigDecimal.ZERO;
        if (insurance.add(discount).compareTo(total) > 0) {
            throw ApiException.badRequest("INVALID_DEDUCTION",
                    "Tổng BHYT chi trả và giảm giá không được vượt quá tổng tiền hóa đơn");
        }

        OffsetDateTime now = OffsetDateTime.now(clock);
        Long cashierStaffId = cashierUserId != null ? invoices.findStaffIdByUserId(cashierUserId).orElse(null) : null;

        Invoice invoice = new Invoice();
        invoice.setInvoiceNo(generateInvoiceNo(now.toLocalDate()));
        invoice.setEinvoiceCode("EV-" + now.toLocalDate().format(COMPACT_DATE) + "-"
                + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT));
        invoice.setAppointmentId(appointmentId);
        invoice.setPatientId(patientId);
        invoice.setTotal(total);
        invoice.setInsuranceAmount(insurance);
        invoice.setDiscountAmount(discount);
        invoice.setPaymentMethod(req.paymentMethod());
        invoice.setGatewayTxnId(txnId);
        invoice.setStatus(Invoice.Status.PAID);
        invoice.setCashierId(cashierStaffId);
        invoice.setPaidAt(now);
        invoice.setCreatedAt(now);
        invoice.setNote(req.note() == null || req.note().isBlank() ? null : req.note().trim());
        invoice = invoices.save(invoice);

        for (InvoiceItem item : itemsToSave) {
            item.setInvoice(invoice);
            invoiceItems.save(item);
        }

        return invoiceDetail(invoice.getId());
    }

    @Transactional(readOnly = true)
    public InvoiceDetail invoiceDetail(Long invoiceId) {
        Invoice inv = invoices.findById(invoiceId)
                .orElseThrow(() -> ApiException.notFound("INVOICE_NOT_FOUND", "Hóa đơn không tồn tại"));

        Object[] ctx = inv.getAppointmentId() != null
                ? invoices.findAppointmentBillingContext(inv.getAppointmentId()).stream().findFirst().orElse(null)
                : null;

        String cashierName = inv.getCashierId() != null
                ? invoices.findStaffNameById(inv.getCashierId()).orElse("Quản trị viên")
                : "Quản trị viên";

        List<InvoiceItemDto> items = invoiceItems.findByInvoiceIdOrderByIdAsc(inv.getId()).stream()
                .map(it -> new InvoiceItemDto(
                        it.getId(),
                        it.getService() != null ? it.getService().getId() : null,
                        it.getService() != null ? it.getService().getName() : "Dịch vụ / Thuốc",
                        it.getService() != null ? it.getService().getType() : null,
                        it.getQuantity(),
                        it.getUnitPrice(),
                        it.getAmount()))
                .toList();

        return new InvoiceDetail(
                inv.getId(),
                inv.getInvoiceNo(),
                inv.getEinvoiceCode(),
                inv.getAppointmentId(),
                ctx != null ? toStr(ctx[1]) : null,
                ctx != null ? toLocalDate(ctx[2]) : null,
                inv.getPatientId(),
                ctx != null ? toStr(ctx[7]) : null,
                ctx != null ? toStr(ctx[8]) : null,
                ctx != null ? toStr(ctx[9]) : null,
                ctx != null ? toStr(ctx[10]) : null,
                ctx != null ? toStr(ctx[11]) : null,
                ctx != null ? toStr(ctx[14]) : null,
                ctx != null ? toStr(ctx[16]) : null,
                ctx != null ? toStr(ctx[17]) : null,
                inv.getTotal(),
                inv.getInsuranceAmount(),
                inv.getDiscountAmount(),
                payableOf(inv),
                inv.getPaymentMethod(),
                inv.getGatewayTxnId(),
                inv.getStatus(),
                cashierName,
                inv.getPaidAt(),
                inv.getCreatedAt(),
                inv.getNote(),
                inv.getRefundReason(),
                items);
    }

    public InvoiceDetail refund(Long invoiceId, RefundRequest req) {
        Invoice inv = invoices.findById(invoiceId)
                .orElseThrow(() -> ApiException.notFound("INVOICE_NOT_FOUND", "Hóa đơn không tồn tại"));
        if (inv.getStatus() != Invoice.Status.PAID) {
            throw new ApiException(HttpStatus.CONFLICT, "INVOICE_NOT_REFUNDABLE",
                    "Chỉ hoàn tiền được cho hóa đơn đang ở trạng thái Đã thanh toán");
        }
        inv.setStatus(Invoice.Status.REFUNDED);
        inv.setRefundReason(req.reason().trim());
        invoices.save(inv);
        return invoiceDetail(inv.getId());
    }

    private Object[] requireAppointmentContext(Long appointmentId) {
        List<Object[]> rows = invoices.findAppointmentBillingContext(appointmentId);
        if (rows.isEmpty()) {
            throw ApiException.notFound("APPOINTMENT_NOT_FOUND", "Lịch hẹn không tồn tại");
        }
        return rows.get(0);
    }

    private String generateInvoiceNo(LocalDate date) {
        String prefix = "HD" + date.format(COMPACT_DATE) + "-";
        for (int i = 0; i < 8; i++) {
            String candidate = prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase(Locale.ROOT);
            if (!invoices.existsByInvoiceNo(candidate)) {
                return candidate;
            }
        }
        return prefix + String.valueOf(System.currentTimeMillis()).substring(7);
    }

    private static BigDecimal payableOf(Invoice inv) {
        BigDecimal total = inv.getTotal() != null ? inv.getTotal() : BigDecimal.ZERO;
        BigDecimal ins = inv.getInsuranceAmount() != null ? inv.getInsuranceAmount() : BigDecimal.ZERO;
        BigDecimal disc = inv.getDiscountAmount() != null ? inv.getDiscountAmount() : BigDecimal.ZERO;
        BigDecimal result = total.subtract(ins).subtract(disc);
        return result.compareTo(BigDecimal.ZERO) < 0 ? BigDecimal.ZERO : result;
    }

    private record LabAgg(Long serviceId, String name, BigDecimal price, int qty) {}

    private static boolean containsIgnoreCase(String value, String kw) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(kw);
    }

    private static Long toLong(Object v) {
        return v == null ? null : ((Number) v).longValue();
    }

    private static Integer toInt(Object v) {
        return v == null ? null : ((Number) v).intValue();
    }

    private static BigDecimal toBigDecimal(Object v) {
        if (v == null) return BigDecimal.ZERO;
        if (v instanceof BigDecimal bd) return bd;
        return new BigDecimal(v.toString());
    }

    private static String toStr(Object v) {
        return v == null ? null : v.toString();
    }

    private static boolean toBoolean(Object v) {
        if (v == null) return false;
        if (v instanceof Boolean b) return b;
        return Boolean.parseBoolean(v.toString());
    }

    private static LocalDate toLocalDate(Object v) {
        if (v == null) return null;
        if (v instanceof LocalDate ld) return ld;
        if (v instanceof Date d) return d.toLocalDate();
        return LocalDate.parse(v.toString());
    }
}
