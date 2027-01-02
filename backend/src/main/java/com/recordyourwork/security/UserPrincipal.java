package com.recordyourwork.security;

import com.recordyourwork.rbac.model.RoleType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

public class UserPrincipal implements UserDetails {

    private final Long userId;
    private final String email;
    private final String passwordHash;
    private final String role;
    private final Long departmentId;
    private final List<String> permissions;
    private final boolean active;
    private final boolean emailVerified;

    public UserPrincipal(
            Long userId,
            String email,
            String passwordHash,
            String role,
            boolean active,
            boolean emailVerified
    ) {
        this(userId, email, passwordHash, role, null, List.of(), active, emailVerified);
    }

    public UserPrincipal(
            Long userId,
            String email,
            String passwordHash,
            String role,
            Long departmentId,
            List<String> permissions,
            boolean active,
            boolean emailVerified
    ) {
        this.userId = userId;
        this.email = email;
        this.passwordHash = passwordHash;
        this.role = RoleType.normalizeName(role);
        this.departmentId = departmentId;
        this.permissions = permissions == null ? List.of() : List.copyOf(permissions);
        this.active = active;
        this.emailVerified = emailVerified;
    }

    public Long getUserId() {
        return userId;
    }

    public String getRole() {
        return role;
    }

    public Long getDepartmentId() {
        return departmentId;
    }

    public List<String> getPermissions() {
        return permissions;
    }

    public boolean isEmailVerified() {
        return emailVerified;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        List<GrantedAuthority> list = new ArrayList<>(1 + permissions.size());
        list.add(new SimpleGrantedAuthority("ROLE_" + role));
        for (String perm : permissions) {
            list.add(new SimpleGrantedAuthority("PERM_" + perm));
        }
        return list;
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isAccountNonExpired() {
        return active;
    }

    @Override
    public boolean isAccountNonLocked() {
        return active;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return active;
    }

    @Override
    public boolean isEnabled() {
        return active;
    }
}
