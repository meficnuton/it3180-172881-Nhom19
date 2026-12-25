package vn.bluemoon;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Không tiếp tục dùng quyền cũ sau khi tài khoản bị vô hiệu hóa hay đổi vai trò. */
final class ActiveSessionFilter extends OncePerRequestFilter {
    final JdbcTemplate db;

    ActiveSessionFilter(JdbcTemplate db) {
        this.db = db;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest req) {
        String path = req.getServletPath();
        return path != null && (path.equals("/style.css") || path.equals("/module.css")
                || path.startsWith("/css/") || path.equals("/favicon.ico") || path.equals("/login"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)) {
            var roles = db.queryForList(
                    "select role from app_user where username=? and enabled=1 and (locked_until is null or locked_until<=current_timestamp)",
                    String.class, auth.getName());
            if (roles.size() != 1 || auth.getAuthorities().stream().noneMatch(x -> x.getAuthority().equals("ROLE_" + roles.get(0)))) {
                SecurityContextHolder.clearContext();
                var session = req.getSession(false);
                if (session != null) {
                    session.invalidate();
                }
                res.sendRedirect(req.getContextPath() + "/login?error");
                return;
            }
        }
        chain.doFilter(req, res);
    }
}
