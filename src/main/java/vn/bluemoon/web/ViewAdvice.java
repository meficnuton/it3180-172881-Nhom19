package vn.bluemoon.web;

import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import vn.bluemoon.AccountController;
import vn.bluemoon.PeopleController;

/**
 * Đưa các đối tượng định dạng vào model của hai controller nghiệp vụ.
 * Thymeleaf chỉ đọc được bean qua cú pháp @tênBean, nên biểu thức ${fmt.date(...)}
 * trong template cần một thuộc tính model tên "fmt" do advice này cấp.
 */
@ControllerAdvice(assignableTypes = {PeopleController.class, AccountController.class})
public class ViewAdvice {

    private final WebFormat format;

    public ViewAdvice(WebFormat format) {
        this.format = format;
    }

    @ModelAttribute("fmt")
    public WebFormat fmt() {
        return format;
    }
}
