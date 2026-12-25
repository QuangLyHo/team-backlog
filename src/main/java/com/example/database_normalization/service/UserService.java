package com.example.database_normalization.service;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import com.example.database_normalization.dto.UserRequest;
import com.example.database_normalization.dto.UserResponse;
import com.example.database_normalization.entity.User;
import com.example.database_normalization.repository.UserRepository;

@Service
public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public Page<UserResponse> getAllUsers(Pageable pageable) {
        return userRepository.findAll(pageable)
                .map(UserResponse::from);
    }

    public Optional<UserResponse> getUserById(Long id) {
        return userRepository.findById(id).map(UserResponse::from);
    }

    public UserResponse createUser(UserRequest request) {
        checkAdmin();

        User user = new User();

        user.setEmail(request.email());
        user.setFirstName(request.firstName());
        user.setLastName(request.lastName());
        
        return UserResponse.from(userRepository.save(user));
    }

    public Optional<UserResponse> updateUser(Long id, UserRequest request) {
        checkOwnerOrAdmin(id);

        return userRepository.findById(id).map(existingUser -> {
            existingUser.setEmail(request.email());
            existingUser.setFirstName(request.firstName());
            existingUser.setLastName(request.lastName());

            return UserResponse.from(userRepository.save(existingUser));
        });
    }

    public boolean deleteUser(Long id) {
        checkOwnerOrAdmin(id);

        if (!userRepository.existsById(id)) {
            return false;
        }

        userRepository.deleteById(id);
        return true;
    }

    private void checkAdmin() {
        if (!isCurrentUserAdmin()) {
            throw new AccessDeniedException("Only an admin can do this");
        }
    }

    private void checkOwnerOrAdmin(Long userId) {
        if (isCurrentUserAdmin()) {
            return;
        }

        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User currentUser = userRepository.findByEmail(email);

        if (currentUser == null || !currentUser.getId().equals(userId)) {
            throw new AccessDeniedException("You can only change your own account");
        }
    }

    private boolean isCurrentUserAdmin() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_ADMIN"));
    }
}
