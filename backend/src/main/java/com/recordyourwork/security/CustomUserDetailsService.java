package com.recordyourwork.security;

import com.recordyourwork.rbac.service.RbacService;
import com.recordyourwork.user.entity.User;
import com.recordyourwork.user.repository.UserRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;
    private final RbacService rbacService;

    public CustomUserDetailsService(UserRepository userRepository, RbacService rbacService) {
        this.userRepository = userRepository;
        this.rbacService = rbacService;
    }

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
        boolean active = "ACTIVE".equalsIgnoreCase(user.getStatus()) && user.getDeletedAt() == null;
        return new UserPrincipal(
                user.getUserId(),
                user.getEmail(),
                user.getPasswordHash(),
                user.getRole(),
                user.getDepartmentId(),
                rbacService.getPermissionNamesForRole(user.getRole()),
                active,
                user.isEmailVerified()
        );
    }
}
