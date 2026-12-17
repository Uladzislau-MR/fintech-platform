package com.innowise.userservice.controller;

import com.innowise.userservice.dto.UserDto;
import com.innowise.userservice.dto.UserStatusDto;
import com.innowise.userservice.security.CurrentUser;
import com.innowise.userservice.service.UserService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * /me endpoints work on the caller's own profile (id taken from the token);
 * endpoints with an explicit {id} are for ADMIN only.
 */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private static final String ADMIN = "hasRole('ADMIN')";
    private static final String USER_OR_ADMIN = "hasAnyRole('USER', 'ADMIN')";

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/me")
    @PreAuthorize(USER_OR_ADMIN)
    public ResponseEntity<UserDto> getCurrentUser(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(userService.findById(CurrentUser.id(jwt)));
    }

    /**
     * Updates the caller's own name, surname, birth date and email. The active flag cannot be
     * changed here: activation is an ADMIN operation.
     */
    @PutMapping("/me")
    @PreAuthorize(USER_OR_ADMIN)
    public ResponseEntity<UserDto> updateCurrentUser(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody UserDto userDto
    ) {
        UserDto withoutStatus = new UserDto(null, userDto.name(), userDto.surname(),
                userDto.birthDate(), userDto.email(), null, null);
        return ResponseEntity.ok(userService.updateUser(CurrentUser.id(jwt), withoutStatus));
    }

    @GetMapping("/{id}")
    @PreAuthorize(ADMIN)
    public ResponseEntity<UserDto> getUser(@PathVariable Long id) {
        return ResponseEntity.ok(userService.findById(id));
    }

    @GetMapping
    @PreAuthorize(ADMIN)
    public ResponseEntity<Page<UserDto>> getAllUsers(
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String surname,
            Pageable pageable
    ) {
        return ResponseEntity.ok(userService.findByFilters(name, surname, pageable));
    }

    @PostMapping
    @PreAuthorize(ADMIN)
    public ResponseEntity<UserDto> createUser(@Valid @RequestBody UserDto userDto) {
        UserDto created = userService.createUser(userDto);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize(ADMIN)
    public ResponseEntity<UserDto> updateUser(
            @PathVariable Long id,
            @Valid @RequestBody UserDto userDto
    ) {
        return ResponseEntity.ok(userService.updateUser(id, userDto));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize(ADMIN)
    public ResponseEntity<Void> deleteUser(@PathVariable Long id) {
        userService.deleteUser(id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize(ADMIN)
    public ResponseEntity<UserDto> updateUserStatus(
            @PathVariable Long id,
            @Valid @RequestBody UserStatusDto statusDto
    ) {
        return ResponseEntity.ok(userService.updateUserStatus(id, statusDto.active()));
    }
}
