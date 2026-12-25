package vn.bluemoon;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import vn.bluemoon.people.ChangeEntry;
import vn.bluemoon.people.ExcelImportService;
import vn.bluemoon.people.Household;
import vn.bluemoon.people.PeopleService;
import vn.bluemoon.people.Resident;
import vn.bluemoon.web.Access;
import vn.bluemoon.web.AccessService;
import vn.bluemoon.web.Checks;
import vn.bluemoon.web.Dates;
import vn.bluemoon.web.Errors;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * UC005 - UC009: hộ gia đình, nhân khẩu, biến động cư trú, tìm kiếm và nhập Excel.
 * Quyền được kiểm tra ở máy chủ: chỉ Quản trị viên BQL được thêm/sửa/hủy;
 * Thủ quỹ xem và tra cứu; Tổ trưởng dân phố chỉ đọc trong phạm vi tổ của mình.
 */
@Controller
public class PeopleController {

    private final PeopleService people;
    private final ExcelImportService excel;
    private final AccessService accessService;

    public PeopleController(PeopleService people, ExcelImportService excel, AccessService accessService) {
        this.people = people;
        this.excel = excel;
        this.accessService = accessService;
    }

    // ------------------------------------------------------------------ UC005 hộ gia đình

    @GetMapping("/households")
    public String list(@RequestParam(required = false) String q,
                       @RequestParam(required = false) Integer floor,
                       @RequestParam(required = false) String area,
                       @RequestParam(required = false) String state,
                       Authentication authentication, Model model) {
        Access me = accessService.current(authentication);
        String effectiveArea = me.isLeader() ? accessService.enforceArea(me, area) : (area == null ? "" : area.trim());
        model.addAttribute("me", me);
        model.addAttribute("q", q == null ? "" : q);
        model.addAttribute("floor", floor);
        model.addAttribute("area", area);
        model.addAttribute("state", state == null ? "" : state);
        model.addAttribute("areas", people.areas());
        model.addAttribute("floors", people.floors());
        model.addAttribute("rows", people.households(q, floor, effectiveArea.isEmpty() ? null : effectiveArea, state));
        return "people/households";
    }

    @GetMapping("/households/new")
    public String createForm(Authentication authentication, Model model) {
        Access me = accessService.current(authentication);
        requireEdit(me);
        Household h = new Household();
        if (me.getArea() != null) {
            h.setArea(me.getArea());
        }
        model.addAttribute("me", me);
        model.addAttribute("household", h);
        model.addAttribute("areas", people.areas());
        model.addAttribute("mode", "create");
        model.addAttribute("suggestedCode", suggestCode());
        return "people/household-form";
    }

    @PostMapping("/households")
    public String create(@RequestParam String code,
                         @RequestParam String apartment,
                         @RequestParam String ownerName,
                         @RequestParam String areaSqm,
                         @RequestParam String area,
                         @RequestParam(required = false) String floorNo,
                         @RequestParam(required = false) String phone,
                         Authentication authentication, Model model, RedirectAttributes flash) {
        Access me = accessService.current(authentication);
        requireEdit(me);

        Household h = readHousehold(null, code, apartment, ownerName, areaSqm, area, floorNo, phone);
        Errors errors = validateHousehold(h, null);
        if (errors.any()) {
            model.addAttribute("me", me);
            model.addAttribute("household", h);
            model.addAttribute("errors", errors.asMap());
            model.addAttribute("areas", people.areas());
            model.addAttribute("mode", "create");
            model.addAttribute("suggestedCode", suggestCode());
            return "people/household-form";
        }
        long id = people.insertHousehold(h);
        flash.addFlashAttribute("ok", "Đã thêm hộ " + h.getCode() + " (" + h.getApartment() + ").");
        return "redirect:/households/" + id;
    }

    @GetMapping("/households/{id}")
    public String detail(@PathVariable long id,
                         @RequestParam(required = false) String status,
                         Authentication authentication, Model model) {
        Access me = accessService.current(authentication);
        Household h = people.household(id);
        if (h == null) {
            throw new AccessDeniedException("Không tìm thấy hộ gia đình");
        }
        requireScope(me, h);
        model.addAttribute("me", me);
        model.addAttribute("household", h);
        model.addAttribute("statuses", PeopleService.STATUSES);
        model.addAttribute("genders", PeopleService.GENDERS);
        model.addAttribute("registrations", PeopleService.REGISTRATIONS);
        model.addAttribute("changeTypes", PeopleService.CHANGE_TYPES);
        model.addAttribute("residents", people.residentsOf(id));
        model.addAttribute("changes", people.changesOfHousehold(id));
        model.addAttribute("staying", people.countStaying(id));
        model.addAttribute("outstanding", people.outstanding(id));
        model.addAttribute("canEdit", me.canEditPeople());
        model.addAttribute("statusFilter", status == null ? "" : status);
        return "people/household-detail";
    }

    @GetMapping("/households/{id}/edit")
    public String editForm(@PathVariable long id, Authentication authentication, Model model) {
        Access me = accessService.current(authentication);
        requireEdit(me);
        Household h = people.household(id);
        if (h == null) {
            throw new AccessDeniedException("Không tìm thấy hộ gia đình");
        }
        requireScope(me, h);
        model.addAttribute("me", me);
        model.addAttribute("household", h);
        model.addAttribute("areas", people.areas());
        model.addAttribute("mode", "edit");
        model.addAttribute("suggestedCode", h.getCode());
        return "people/household-form";
    }

    @PostMapping("/households/{id}")
    public String update(@PathVariable long id,
                         @RequestParam String code,
                         @RequestParam String apartment,
                         @RequestParam String ownerName,
                         @RequestParam String areaSqm,
                         @RequestParam String area,
                         @RequestParam(required = false) String floorNo,
                         @RequestParam(required = false) String phone,
                         Authentication authentication, Model model, RedirectAttributes flash) {
        Access me = accessService.current(authentication);
        requireEdit(me);
        Household existing = people.household(id);
        if (existing == null) {
            throw new AccessDeniedException("Không tìm thấy hộ gia đình");
        }
        requireScope(me, existing);

        Household h = readHousehold(id, code, apartment, ownerName, areaSqm, area, floorNo, phone);
        h.setActive(existing.isActive());
        Errors errors = validateHousehold(h, id);
        if (errors.any()) {
            model.addAttribute("me", me);
            model.addAttribute("household", h);
            model.addAttribute("errors", errors.asMap());
            model.addAttribute("areas", people.areas());
            model.addAttribute("mode", "edit");
            model.addAttribute("suggestedCode", h.getCode());
            return "people/household-form";
        }
        people.updateHousehold(h);
        flash.addFlashAttribute("ok", "Đã cập nhật hộ " + h.getCode() + ".");
        return "redirect:/households/" + id;
    }

    /** Hủy logic hộ đã chuyển đi: giữ nguyên bản ghi và lịch sử biên lai (UC005 - 3b). */
    @PostMapping("/households/{id}/deactivate")
    public String deactivate(@PathVariable long id,
                             Authentication authentication, RedirectAttributes flash) {
        Access me = accessService.current(authentication);
        requireEdit(me);
        Household h = people.household(id);
        if (h == null) {
            throw new AccessDeniedException("Không tìm thấy hộ gia đình");
        }
        requireScope(me, h);
        if (!h.isActive()) {
            flash.addFlashAttribute("warn", "Hộ " + h.getCode() + " đã ở trạng thái đã chuyển đi.");
            return "redirect:/households/" + id;
        }
        BigDecimal debt = people.outstanding(id);
        people.deactivateHousehold(id);
        String message = "Đã chuyển hộ " + h.getCode() + " sang trạng thái đã chuyển đi; lịch sử được giữ nguyên.";
        if (debt.signum() > 0) {
            message += " Cảnh báo: hộ còn nợ " + debt.toPlainString() + " đ.";
        }
        flash.addFlashAttribute("ok", message);
        return "redirect:/households/" + id;
    }

    // ------------------------------------------------------------------ UC006 nhân khẩu

    @PostMapping("/households/{id}/residents")
    public String addResident(@PathVariable long id,
                              @RequestParam String fullName,
                              @RequestParam(required = false) String birthDate,
                              @RequestParam(required = false) String gender,
                              @RequestParam(required = false) String identityNo,
                              @RequestParam(required = false) String phone,
                              @RequestParam(required = false) String status,
                              @RequestParam(required = false) String registrationType,
                              Authentication authentication, RedirectAttributes flash) {
        Access me = accessService.current(authentication);
        requireEdit(me);
        Household h = people.household(id);
        if (h == null) {
            throw new AccessDeniedException("Không tìm thấy hộ gia đình");
        }
        requireScope(me, h);

        Resident r = new Resident();
        r.setHouseholdId(id);
        r.setFullName(Checks.trim(fullName));
        r.setBirthDate(Dates.parse(birthDate));
        r.setGender(Checks.trim(gender));
        r.setIdentityNo(Checks.nullIfBlank(identityNo));
        r.setPhone(Checks.nullIfBlank(phone));
        r.setStatus(Checks.blank(status) ? PeopleService.STAYING : status);
        r.setRegistrationType(Checks.blank(registrationType) ? PeopleService.REG_PERMANENT : registrationType);

        String error = validateResident(r, null);
        if (error != null) {
            flash.addFlashAttribute("error", error);
            return "redirect:/households/" + id;
        }
        long residentId = people.insertResident(r);
        people.insertChange(residentId, PeopleService.CHANGE_ADD,
                LocalDate.now(), "Thêm nhân khẩu vào hộ");
        flash.addFlashAttribute("ok", "Đã thêm nhân khẩu " + r.getFullName() + ".");
        return "redirect:/households/" + id;
    }

    @PostMapping("/households/{hid}/residents/{rid}")
    public String updateResident(@PathVariable long hid,
                                 @PathVariable long rid,
                                 @RequestParam String fullName,
                                 @RequestParam(required = false) String birthDate,
                                 @RequestParam(required = false) String gender,
                                 @RequestParam(required = false) String identityNo,
                                 @RequestParam(required = false) String phone,
                                 @RequestParam(required = false) String status,
                                 @RequestParam(required = false) String registrationType,
                                 Authentication authentication, RedirectAttributes flash) {
        Access me = accessService.current(authentication);
        requireEdit(me);
        Household h = people.household(hid);
        Resident current = people.resident(rid);
        if (h == null || current == null || current.getHouseholdId() != hid) {
            throw new AccessDeniedException("Không tìm thấy nhân khẩu trong hộ");
        }
        requireScope(me, h);

        Resident r = new Resident();
        r.setId(rid);
        r.setHouseholdId(hid);
        r.setFullName(Checks.trim(fullName));
        r.setBirthDate(Dates.parse(birthDate));
        r.setGender(Checks.trim(gender));
        r.setIdentityNo(Checks.nullIfBlank(identityNo));
        r.setPhone(Checks.nullIfBlank(phone));
        r.setStatus(Checks.blank(status) ? current.getStatus() : status);
        r.setRegistrationType(Checks.blank(registrationType) ? current.getRegistrationType() : registrationType);

        String error = validateResident(r, rid);
        if (error != null) {
            flash.addFlashAttribute("error", error);
            return "redirect:/households/" + hid;
        }
        people.updateResident(r);
        if (!r.getStatus().equals(current.getStatus())) {
            people.insertChange(rid, changeTypeFor(r.getStatus()), LocalDate.now(),
                    "Đổi trạng thái cư trú từ " + current.getStatus() + " sang " + r.getStatus());
        }
        flash.addFlashAttribute("ok", "Đã cập nhật nhân khẩu " + r.getFullName() + ".");
        return "redirect:/households/" + hid;
    }

    /** Nhân khẩu đã có lịch sử biến động được hướng dẫn chuyển trạng thái thay vì xóa cứng. */
    @PostMapping("/households/{hid}/residents/{rid}/delete")
    public String deleteResident(@PathVariable long hid,
                                 @PathVariable long rid,
                                 Authentication authentication, RedirectAttributes flash) {
        Access me = accessService.current(authentication);
        requireEdit(me);
        Household h = people.household(hid);
        Resident r = people.resident(rid);
        if (h == null || r == null || r.getHouseholdId() != hid) {
            throw new AccessDeniedException("Không tìm thấy nhân khẩu trong hộ");
        }
        requireScope(me, h);
        if (people.hasSubstantiveChanges(rid)) {
            flash.addFlashAttribute("warn", "Nhân khẩu đã có lịch sử biến động nên không xóa cứng. "
                    + "Hãy ghi nhận biến động \"Chuyển khẩu đi\" để giữ lịch sử.");
            return "redirect:/households/" + hid;
        }
        people.deleteResident(rid);
        flash.addFlashAttribute("ok", "Đã xóa nhân khẩu " + r.getFullName() + ".");
        return "redirect:/households/" + hid;
    }

    // ------------------------------------------------------------------ UC007 biến động

    @PostMapping("/households/{id}/changes")
    public String recordChange(@PathVariable long id,
                               @RequestParam long residentId,
                               @RequestParam String changeType,
                               @RequestParam String changedOn,
                               @RequestParam(required=false) String untilDate,
                               @RequestParam(required = false) String note,
                               Authentication authentication, RedirectAttributes flash) {
        Access me = accessService.current(authentication);
        requireEdit(me);
        Household h = people.household(id);
        Resident r = people.resident(residentId);
        if (h == null || r == null || r.getHouseholdId() != id) {
            throw new AccessDeniedException("Không tìm thấy nhân khẩu trong hộ");
        }
        requireScope(me, h);

        if (!PeopleService.CHANGE_TYPES.contains(changeType)) {
            flash.addFlashAttribute("error", "Loại biến động không hợp lệ.");
            return "redirect:/households/" + id;
        }
        LocalDate on = Dates.parse(changedOn);
        if (on == null) {
            flash.addFlashAttribute("error", "Ngày phát sinh không hợp lệ (định dạng dd/MM/yyyy).");
            return "redirect:/households/" + id;
        }
        if (on.isAfter(LocalDate.now())) {
            flash.addFlashAttribute("error", "Ngày phát sinh không được lớn hơn ngày hiện tại.");
            return "redirect:/households/" + id;
        }
        if (Checks.tooLong(note, 500)) {
            flash.addFlashAttribute("error", "Ghi chú tối đa 500 ký tự.");
            return "redirect:/households/" + id;
        }
        LocalDate until = Dates.parse(untilDate);
        if(untilDate!=null && !untilDate.isBlank() && (until==null || until.isBefore(on) || !(PeopleService.CHANGE_TEMP_ABSENT.equals(changeType)||PeopleService.CHANGE_TEMP_RESIDE.equals(changeType)))){flash.addFlashAttribute("error","Thời hạn chỉ dành cho tạm trú/tạm vắng và không được trước ngày phát sinh.");return "redirect:/households/"+id;}
        people.recordChange(r, changeType, on, Checks.nullIfBlank(note),until);
        flash.addFlashAttribute("ok", "Đã ghi nhận biến động \"" + changeType + "\" cho " + r.getFullName()
                + " và cập nhật trạng thái cư trú.");
        return "redirect:/households/" + id;
    }

    @GetMapping("/changes")
    public String changes(@RequestParam(required = false) String type,
                          @RequestParam(required = false) String q,
                          Authentication authentication, Model model) {
        Access me = accessService.current(authentication);
        model.addAttribute("me", me);
        model.addAttribute("type", type == null ? "" : type);
        model.addAttribute("q", q == null ? "" : q);
        model.addAttribute("types", PeopleService.CHANGE_TYPES);
        model.addAttribute("rows", people.changes(type, q, me.getScopeArea(), 500));
        return "people/changes";
    }

    // ------------------------------------------------------------------ UC008 tìm kiếm

    @GetMapping("/residents")
    public String search(@RequestParam(required = false) String q,
                         @RequestParam(required = false) String status,
                         Authentication authentication, Model model) {
        Access me = accessService.current(authentication);
        model.addAttribute("me", me);
        model.addAttribute("q", q == null ? "" : q);
        model.addAttribute("status", status == null ? "" : status);
        model.addAttribute("statuses", PeopleService.STATUSES);
        List<Resident> rows = (q == null || q.isBlank()) && (status == null || status.isBlank())
                ? List.of()
                : people.searchResidents(q, status, me.getScopeArea());
        model.addAttribute("rows", rows);
        model.addAttribute("searched", q != null || status != null);
        return "people/residents";
    }

    // ------------------------------------------------------------------ UC009 nhập Excel

    @GetMapping("/households/import")
    public String importForm(Authentication authentication, Model model) {
        Access me = accessService.current(authentication);
        requireEdit(me);
        model.addAttribute("me", me);
        return "people/import";
    }

    @PostMapping("/households/import")
    public String importFile(@RequestParam("file") MultipartFile file,
                             Authentication authentication, Model model, RedirectAttributes flash) {
        Access me = accessService.current(authentication);
        requireEdit(me);
        if (file == null || file.isEmpty()) {
            flash.addFlashAttribute("error", "Vui lòng chọn tệp Excel .xlsx cần nhập.");
            return "redirect:/households/import";
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
        if (!name.endsWith(".xlsx")) {
            flash.addFlashAttribute("error", "Tệp không đúng định dạng .xlsx.");
            return "redirect:/households/import";
        }
        ExcelImportService.Result result;
        try {
            result = excel.importWorkbook(file.getInputStream());
        } catch (IOException ex) {
            flash.addFlashAttribute("error", "Không đọc được tệp tải lên: " + ex.getMessage());
            return "redirect:/households/import";
        }
        model.addAttribute("me", me);
        model.addAttribute("result", result);
        model.addAttribute("fileName", file.getOriginalFilename());
        return "people/import";
    }

    @GetMapping("/households/import/template")
    public ResponseEntity<byte[]> template(Authentication authentication) throws IOException {
        Access me = accessService.current(authentication);
        requireEdit(me);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        excel.writeTemplate(out);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("mau-nhap-ho-nhan-khau.xlsx", java.nio.charset.StandardCharsets.UTF_8).build());
        return new ResponseEntity<>(out.toByteArray(), headers, 200);
    }

    // ------------------------------------------------------------------ kiểm tra dùng chung

    private Household readHousehold(Long id, String code, String apartment, String ownerName,
                                    String areaSqm, String area, String floorNo, String phone) {
        Household h = new Household();
        if (id != null) {
            h.setId(id);
        }
        h.setCode(Checks.trim(code));
        h.setApartment(Checks.trim(apartment));
        h.setOwnerName(Checks.trim(ownerName));
        h.setAreaSqm(Checks.toDecimal(areaSqm));
        h.setArea(Checks.trim(area));
        h.setFloorNo(Checks.toInteger(floorNo));
        h.setPhone(Checks.nullIfBlank(phone));
        h.setActive(true);
        return h;
    }

    private Errors validateHousehold(Household h, Long excludeId) {
        Errors errors = new Errors();
        if (h.getCode().isEmpty()) {
            errors.add("code", "Bắt buộc nhập mã hộ.");
        } else if (!h.getCode().matches("^[A-Za-z0-9._\\-]{2,45}$")) {
            errors.add("code", "Mã hộ chỉ gồm chữ, số, dấu chấm, gạch dưới hoặc gạch nối (2-45 ký tự).");
        } else if (people.codeTaken(h.getCode(), excludeId)) {
            errors.add("code", "Mã hộ đã tồn tại trong hệ thống.");
        }
        if (h.getApartment().isEmpty()) {
            errors.add("apartment", "Bắt buộc nhập số căn hộ.");
        } else if (h.getApartment().length() > 45) {
            errors.add("apartment", "Số căn hộ tối đa 45 ký tự.");
        } else if (people.apartmentTaken(h.getApartment(), excludeId)) {
            errors.add("apartment", "Số căn hộ đã được đăng ký cho hộ đang cư trú khác.");
        }
        if (h.getOwnerName().isEmpty()) {
            errors.add("ownerName", "Bắt buộc nhập họ tên chủ hộ.");
        } else if (h.getOwnerName().length() < 2 || h.getOwnerName().length() > 120) {
            errors.add("ownerName", "Họ tên chủ hộ từ 2 đến 120 ký tự.");
        }
        if (h.getAreaSqm() == null) {
            errors.add("areaSqm", "Diện tích phải là số, ví dụ 75.5.");
        } else if (h.getAreaSqm().signum() <= 0) {
            errors.add("areaSqm", "Diện tích phải lớn hơn 0.");
        } else if (h.getAreaSqm().scale() > 2) {
            errors.add("areaSqm", "Diện tích tối đa 2 chữ số thập phân.");
        } else if (h.getAreaSqm().compareTo(new BigDecimal("10000")) >= 0) {
            errors.add("areaSqm", "Diện tích không hợp lệ cho một căn hộ.");
        }
        if (h.getArea().isEmpty()) {
            errors.add("area", "Bắt buộc chọn tổ dân phố.");
        } else if (h.getArea().length() > 80) {
            errors.add("area", "Tổ dân phố tối đa 80 ký tự.");
        }
        if (h.getFloorNo() != null && (h.getFloorNo() < 1 || h.getFloorNo() > 30)) {
            errors.add("floorNo", "Tầng phải trong khoảng 1 đến 30.");
        }
        if (h.getPhone() != null && !h.getPhone().matches("^0\\d{9}$")) {
            errors.add("phone", "Số điện thoại phải gồm 10 chữ số và bắt đầu bằng 0.");
        }
        return errors;
    }

    /**
     * UC006: họ tên, ngày sinh, giới tính bắt buộc; CCCD (nếu nhập) đúng 12 số và duy nhất;
     * ngày sinh không lớn hơn hiện tại. Trả thông báo lỗi đầu tiên hoặc null nếu hợp lệ.
     */
    private String validateResident(Resident r, Long excludeId) {
        if (r.getFullName().isEmpty()) {
            return "Bắt buộc nhập họ tên nhân khẩu.";
        }
        if (r.getFullName().length() < 2 || r.getFullName().length() > 120) {
            return "Họ tên nhân khẩu từ 2 đến 120 ký tự.";
        }
        if (r.getBirthDate() == null) {
            return "Ngày sinh không hợp lệ (định dạng dd/MM/yyyy).";
        }
        if (r.getBirthDate().isAfter(LocalDate.now())) {
            return "Ngày sinh không được lớn hơn ngày hiện tại.";
        }
        if (!PeopleService.GENDERS.contains(r.getGender())) {
            return "Giới tính phải là Nam hoặc Nữ.";
        }
        if (!PeopleService.STATUSES.contains(r.getStatus())) {
            return "Trạng thái cư trú không hợp lệ.";
        }
        if (r.getRegistrationType() != null && !PeopleService.REGISTRATIONS.contains(r.getRegistrationType())) {
            return "Loại cư trú phải là Thường trú hoặc Tạm trú.";
        }
        if (r.getIdentityNo() != null && !r.getIdentityNo().matches("^\\d{12}$")) {
            return "Số CCCD phải gồm đúng 12 chữ số.";
        }
        if (r.getIdentityNo() != null && people.identityTaken(r.getIdentityNo(), excludeId)) {
            return "Số CCCD đã được đăng ký cho nhân khẩu khác.";
        }
        if (r.getPhone() != null && !r.getPhone().matches("^0\\d{9}$")) {
            return "Số điện thoại phải gồm 10 chữ số và bắt đầu bằng 0.";
        }
        return null;
    }

    private String changeTypeFor(String status) {
        return switch (status) {
            case PeopleService.TEMP_AWAY -> PeopleService.CHANGE_TEMP_ABSENT;
            case PeopleService.MOVED_OUT -> PeopleService.CHANGE_MOVE_OUT;
            default -> PeopleService.CHANGE_ADD;
        };
    }

    private String suggestCode() {
        return "HK-" + java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("yyMMdd"))
                + "-" + (int) (Math.random() * 900 + 100);
    }

    private void requireEdit(Access me) {
        if (!me.canEditPeople()) {
            throw new AccessDeniedException("Chỉ Quản trị viên BQL được thay đổi hồ sơ hộ và nhân khẩu");
        }
    }

    private void requireScope(Access me, Household h) {
        if (!me.canSee(h.getArea())) {
            throw new AccessDeniedException("Hộ này thuộc tổ dân phố ngoài phạm vi được phân công");
        }
    }
}
