package com.example.database_normalization.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import com.example.database_normalization.dto.UserRequest;
import com.example.database_normalization.dto.UserResponse;
import com.example.database_normalization.entity.User;
import com.example.database_normalization.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
public class UserServiceTest {
    
    @Mock
    private UserRepository userRepository;

    @InjectMocks
    public UserService userService;

    @BeforeEach
    void authenticateAsAdmin() {
        authenticateAs("admin@example.com", "ROLE_ADMIN");
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void getAllUsers_delegatesToRepositoryAndReturnsResult() {
        User user = new User();

        user.setEmail("Greg@testEmail.com");
        user.setFirstName("Greg");
        user.setLastName("Hardy");

        PageRequest pageable = PageRequest.of(0, 10);
        Page<User> userPage = new PageImpl<>(List.of(user), pageable, 1);

        when(userRepository.findAll(pageable)).thenReturn(userPage);

        Page<UserResponse> result = userService.getAllUsers(pageable);

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).email()).isEqualTo("Greg@testEmail.com");
        verify(userRepository).findAll(pageable);
    }

    @Test
    void getUserById_whenUserExists_returnsUser() {
        User user = new User();
        user.setId(1L);
        user.setEmail("Greg@testEmail.com");
        user.setFirstName("Greg");
        user.setLastName("Hardy");

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));

        Optional<UserResponse> result = userService.getUserById(1L);

        assertThat(result).isPresent();
        assertThat(result.get().email()).isEqualTo("Greg@testEmail.com");
        verify(userRepository).findById(1L);
    }

    @Test
    void getUserById_whenUserDoesNotExist_returnsEmptyOptional() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        Optional<UserResponse> result = userService.getUserById(99L);

        assertThat(result).isEmpty();
        verify(userRepository).findById(99L);
    }

    @Test
    void updateUser_whenUserExists_updatesAndReturnsUser() {
        User existingUser = new User();
        existingUser.setId(1L);
        existingUser.setEmail("Greg@testEmail.com");
        existingUser.setFirstName("Greg");
        existingUser.setLastName("Hardy");

        UserRequest request = new UserRequest("newEmail@Email.com" ,"newFirst", "newLast");

        when(userRepository.findById(1L)).thenReturn(Optional.of(existingUser));
        when(userRepository.save(existingUser)).thenReturn(existingUser);

        Optional<UserResponse> result = userService.updateUser(1L, request);
        
        assertThat(result).isPresent();
        assertThat(result.get().firstName()).isEqualTo("newFirst");
        assertThat(result.get().lastName()).isEqualTo("newLast");
        assertThat(result.get().email()).isEqualTo("newEmail@Email.com");
        verify(userRepository).save(existingUser);
    }

    @Test
    void updateUser_whenUserDoesNotExist_returnsEmptyOptional() {
        UserRequest request = new UserRequest("new", "first", "last");

        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        Optional<UserResponse> result = userService.updateUser(99L, request);

        assertThat(result).isEmpty();
        verify(userRepository, never()).save(any());
    }

    @Test
    void deleteUser_whenUserExists_deletesAndReturnsTrue() {
        when(userRepository.existsById(1L)).thenReturn(true);

        boolean result = userService.deleteUser(1L);

        assertThat(result).isTrue();
        verify(userRepository).deleteById(1L);
    }

    @Test
    void deleteUser_whenUserDoesNotExist_returnsFalseWithoutDeleting() {
        when(userRepository.existsById(99L)).thenReturn(false);

        boolean result = userService.deleteUser(99L);

        assertThat(result).isFalse();
        verify(userRepository, never()).deleteById(any());
    }

    @Test
    void updateUser_whenUserUpdatesOwnAccount_succeeds() {
        User self = authenticateAsRegularUser(1L);
        UserRequest request = new UserRequest("member@example.com", "newFirst", "newLast");

        when(userRepository.findById(1L)).thenReturn(Optional.of(self));
        when(userRepository.save(self)).thenReturn(self);

        Optional<UserResponse> result = userService.updateUser(1L, request);

        assertThat(result).isPresent();
        assertThat(result.get().firstName()).isEqualTo("newFirst");
    }

    @Test
    void updateUser_whenUserIsNotOwnerOrAdmin_throwsAccessDeniedException() {
        authenticateAsRegularUser(1L);
        UserRequest request = new UserRequest("hijacked@example.com", "first", "last");

        assertThatThrownBy(() -> userService.updateUser(2L, request))
                .isInstanceOf(AccessDeniedException.class);

        verify(userRepository, never()).save(any());
    }

    @Test
    void deleteUser_whenUserIsNotOwnerOrAdmin_throwsAccessDeniedException() {
        authenticateAsRegularUser(1L);

        assertThatThrownBy(() -> userService.deleteUser(2L))
                .isInstanceOf(AccessDeniedException.class);

        verify(userRepository, never()).deleteById(any());
    }

    @Test
    void createUser_whenUserIsNotAdmin_throwsAccessDeniedException() {
        authenticateAs("member@example.com", "ROLE_USER");
        UserRequest request = new UserRequest("new@example.com", "first", "last");

        assertThatThrownBy(() -> userService.createUser(request))
                .isInstanceOf(AccessDeniedException.class);

        verify(userRepository, never()).save(any());
    }

    private User authenticateAsRegularUser(Long id) {
        User user = new User("member@example.com", "Member", "Test");
        user.setId(id);

        authenticateAs(user.getEmail(), "ROLE_USER");
        when(userRepository.findByEmail(user.getEmail())).thenReturn(user);

        return user;
    }

    private void authenticateAs(String email, String role) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                email, null, List.of(new SimpleGrantedAuthority(role))));
    }
}
