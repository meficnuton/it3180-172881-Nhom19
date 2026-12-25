package vn.bluemoon;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

@Configuration
class SecurityConfig {

    @Bean
    PasswordEncoder encoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    UserDetailsService users(JdbcTemplate db) {
        return name -> db.query(
                "select *, (locked_until is not null and locked_until>current_timestamp) as locked from app_user where username=?",
                (r, i) -> User.withUsername(r.getString("username"))
                        .password(r.getString("password_hash"))
                        .roles(r.getString("role"))
                        .disabled(!r.getBoolean("enabled"))
                        .accountLocked(r.getBoolean("locked"))
                        .build(),
                name).stream().findFirst().orElseThrow(() -> new UsernameNotFoundException("Không tìm thấy tài khoản"));
    }

    @Bean
    SecurityFilterChain rules(HttpSecurity http, JdbcTemplate db) throws Exception {
        http.authorizeHttpRequests(a -> a
                        .requestMatchers("/style.css", "/module.css", "/favicon.ico", "/login", "/error").permitAll()
                        .requestMatchers(HttpMethod.GET, "/fees/**", "/rates/**").hasAnyRole("ADMIN", "CASHIER")
                        .requestMatchers("/accounts/**", "/fees/**", "/rates/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/households", "/households/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/households/new", "/households/*/edit", "/households/import/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/payments").hasRole("CASHIER")
                        .requestMatchers("/rounds/**", "/payments/**", "/receipts/**", "/reconcile/**").hasAnyRole("ADMIN", "CASHIER")
                        .anyRequest().authenticated())
                .formLogin(f -> f
                        .loginPage("/login")
                        .successHandler((req, r, auth) -> {
                            db.update("update app_user set locked_until=null,failed_attempts=0 where username=?", auth.getName());
                            r.sendRedirect(req.getContextPath() + "/home");
                        })
                        .failureHandler((req, r, ex) -> {
                            if (ex instanceof BadCredentialsException) {
                                // Cập nhật locked_until trước failed_attempts để tương thích cả MySQL và chuẩn ANSI SQL
                                db.update(
                                        "update app_user set locked_until=if(failed_attempts>=4,date_add(current_timestamp,interval 15 minute),locked_until), "
                                                + "failed_attempts=if(failed_attempts>=4,0,failed_attempts+1) where username=? and enabled=true",
                                        req.getParameter("username"));
                            }
                            r.sendRedirect(req.getContextPath() + "/login?error");
                        }))
                .logout(l -> l.logoutSuccessUrl("/login?logout"));
        http.addFilterBefore(new ActiveSessionFilter(db), AuthorizationFilter.class);
        return http.build();
    }
}
