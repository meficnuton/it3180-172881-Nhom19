package vn.bluemoon;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import vn.bluemoon.accounts.AccountService;
import vn.bluemoon.web.Access;
import vn.bluemoon.web.AccessService;
import vn.bluemoon.web.Checks;
import vn.bluemoon.web.Errors;

import java.util.List;

/**
 * UC003: thông tin cá nhân và đổi mật khẩu cho mọi vai trò.
 * UC004: quản trị tài khoản nhân sự, chỉ dành cho Quản trị viên BQL.
 */
@Controller
public class AccountController {

    private static final List<String> ROLES = List.of("ADMIN", "CASHIER", "LEADER");

    private final AccountService accounts;
    private final AccessService accessService;

    public AccountController(AccountService accounts, AccessService accessService) {
        this.accounts = accounts;
        this.accessService = accessService;
    }

    // ------------------------------------------------------------------ UC003 hồ sơ cá nhân

    @GetMapping("/profile")
    public String profile(Authentication authentication, Model model) {
        Access me = accessService.current(authentication);
        model.addAttribute("me", me);
        model.addAttribute("account", accounts.byUsername(me.getUsername()));
        return "accounts/profile";
    }

    @PostMapping("/profile")
    public String updateProfile(@RequestParam String fullName,
                                Authentication authentication, RedirectAttributes flash) {
        Access me = accessService.current(authentication);
        String name = Checks.trim(fullName);
        if (name.length() < 2 || name.length() > 120) {
            flash.addFlashAttribute("error", "Họ và tên phải từ 2 đến 120 ký tự.");
            return "redirect:/profile";
        }
        accounts.updateProfile(accounts.byUsername(me.getUsername()).getId(), name);
        flash.addFlashAttribute("ok", "Đã cập nhật thông tin cá nhân.");
        return "redirect:/profile";
    }

    @PostMapping("/profile/password")
    public String changePassword(@RequestParam(required = false) String currentPassword,
                                 @RequestParam(required = false) String newPassword,
                                 @RequestParam(required = false) String confirmPassword,
                                 Authentication authentication, RedirectAttributes flash) {
        Access me = accessService.current(authentication);
        String error = accounts.changePassword(
                accounts.byUsername(me.getUsername()).getId(), currentPassword, newPassword, confirmPassword);
        if (error != null) {
            flash.addFlashAttribute("error", error);
        } else {
            flash.addFlashAttribute("ok", "Đã đổi mật khẩu. Mật khẩu mới có hiệu lực từ lần đăng nhập tiếp theo.");
        }
        return "redirect:/profile";
    }

    // ------------------------------------------------------------------ UC004 quản trị tài khoản

    @GetMapping("/accounts")
    public String list(@RequestParam(required = false) String role,
                       @RequestParam(required = false) String state,
                       Authentication authentication, Model model) {
        Access me = accessService.current(authentication);
        requireAdmin(me);
        model.addAttribute("me", me);
        model.addAttribute("role", role == null ? "" : role);
        model.addAttribute("state", state == null ? "" : state);
        model.addAttribute("roles", ROLES);
        model.addAttribute("rows", accounts.list(role, state));
        return "accounts/list";
    }

    @GetMapping("/accounts/new")
    public String createForm(Authentication authentication, Model model) {
        Access me = accessService.current(authentication);
        requireAdmin(me);
        model.addAttribute("me", me);
        model.addAttribute("roles", ROLES);
        model.addAttribute("areas", accounts.areas());
        model.addAttribute("mode", "create");
        return "accounts/form";
    }

    @PostMapping("/accounts")
    public String create(@RequestParam String username,
                         @RequestParam String fullName,
                         @RequestParam String role,
                         @RequestParam(required = false) String area,
                         @RequestParam(required = false) String password,
                         Authentication authentication, Model model, RedirectAttributes flash) {
        Access me = accessService.current(authentication);
        requireAdmin(me);

        String user = Checks.trim(username);
        String name = Checks.trim(fullName);
        Errors errors = new Errors();
        if (!Checks.USERNAME.matcher(user).matches()) {
            errors.add("username", "Tên đăng nhập 4-30 ký tự chữ, số hoặc gạch dưới, không có khoảng trắng.");
        } else if (accounts.usernameTaken(user, null)) {
            errors.add("username", "Tên đăng nhập đã tồn tại trong hệ thống.");
        }
        if (name.length() < 2 || name.length() > 120) {
            errors.add("fullName", "Họ và tên phải từ 2 đến 120 ký tự.");
        }
        String roleError = validateRole(role, area);
        if (roleError != null) {
            errors.add("role", roleError);
        }
        if (!AccountService.isStrong(password)) {
            errors.add("password", "Mật khẩu khởi tạo phải từ 8 đến 64 ký tự gồm chữ hoa, chữ thường, chữ số và ký tự đặc biệt.");
        }
        if (errors.any()) {
            model.addAttribute("me", me);
            model.addAttribute("roles", ROLES);
            model.addAttribute("areas", accounts.areas());
            model.addAttribute("mode", "create");
            model.addAttribute("errors", errors.asMap());
            model.addAttribute("formUsername", user);
            model.addAttribute("formFullName", name);
            model.addAttribute("formRole", role);
            model.addAttribute("formArea", area);
            return "accounts/form";
        }
        accounts.create(user, name, role, "LEADER".equals(role) ? area : null, password);
        flash.addFlashAttribute("ok", "Đã cấp tài khoản " + user + " với vai trò " + Access.roleLabel(role) + ".");
        return "redirect:/accounts";
    }

    @GetMapping("/accounts/{id}/edit")
    public String editForm(@PathVariable long id, Authentication authentication, Model model) {
        Access me = accessService.current(authentication);
        requireAdmin(me);
        AccountService.Account target = accounts.byId(id);
        if (target == null) {
            throw new AccessDeniedException("Không tìm thấy tài khoản");
        }
        model.addAttribute("me", me);
        model.addAttribute("target", target);
        model.addAttribute("roles", ROLES);
        model.addAttribute("areas", accounts.areas());
        return "accounts/edit";
    }

    @PostMapping("/accounts/{id}/role")
    public String updateRole(@PathVariable long id,
                             @RequestParam String role,
                             @RequestParam(required = false) String area,
                             Authentication authentication, RedirectAttributes flash) {
        Access me = accessService.current(authentication);
        requireAdmin(me);
        AccountService.Account target = accounts.byId(id);
        if (target == null) {
            throw new AccessDeniedException("Không tìm thấy tài khoản");
        }
        if (target.getUsername().equals(me.getUsername()) && !"ADMIN".equals(role)) {
            flash.addFlashAttribute("error", "Không thể tự hạ vai trò quản trị của chính tài khoản đang đăng nhập.");
            return "redirect:/accounts/" + id + "/edit";
        }
        String roleError = validateRole(role, area);
        if (roleError != null) {
            flash.addFlashAttribute("error", roleError);
            return "redirect:/accounts/" + id + "/edit";
        }
        accounts.updateRole(id, role, "LEADER".equals(role) ? area : null);
        flash.addFlashAttribute("ok", "Đã cập nhật vai trò của " + target.getUsername()
                + " thành " + Access.roleLabel(role) + ". Áp dụng ngay lập tức (phiên cũ sẽ tự động đăng xuất).");
        return "redirect:/accounts";
    }

    /** Khóa / mở khóa. Chặn tự khóa chính tài khoản đang đăng nhập (UC004 - 3c). */
    @PostMapping("/accounts/{id}/toggle")
    public String toggle(@PathVariable long id, Authentication authentication, RedirectAttributes flash) {
        Access me = accessService.current(authentication);
        requireAdmin(me);
        AccountService.Account target = accounts.byId(id);
        if (target == null) {
            throw new AccessDeniedException("Không tìm thấy tài khoản");
        }
        if (target.getUsername().equals(me.getUsername())) {
            flash.addFlashAttribute("error", "Không thể tự khóa hoặc tự hủy tài khoản đang đăng nhập.");
            return "redirect:/accounts";
        }
        accounts.setEnabled(id, !target.isEnabled());
        flash.addFlashAttribute("ok", (target.isEnabled() ? "Đã khóa" : "Đã mở khóa")
                + " tài khoản " + target.getUsername() + ".");
        return "redirect:/accounts";
    }

    private void requireAdmin(Access me) {
        if (!me.canManageAccounts()) {
            throw new AccessDeniedException("Chỉ Quản trị viên BQL được quản trị tài khoản nhân sự");
        }
    }

    private String validateRole(String role, String area) {
        if (!ROLES.contains(role)) {
            return "Vai trò không hợp lệ.";
        }
        if ("LEADER".equals(role) && Checks.blank(area)) {
            return "Tài khoản Tổ trưởng dân phố bắt buộc chọn tổ dân phố phụ trách.";
        }
        return null;
    }
}
