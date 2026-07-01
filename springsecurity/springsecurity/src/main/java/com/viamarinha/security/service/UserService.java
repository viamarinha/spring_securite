package com.viamarinha.security.service;

import com.viamarinha.security.dto.UserDto;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class UserService {

    private final List<UserDto> users = new ArrayList<>();

    public String addUser(UserDto userDto) {
        users.add(userDto);
        return userDto.toString();
    }

    public UserDto getUserById(String id) {
        return users
                .stream()
                .filter(userDto -> userDto.getId().equals(id))
                .findFirst().orElse(null);
    }

    public UserDto getUserByEmail(String email) {
        return users
                .stream()
                .filter(userDto -> userDto.getEmail().equals(email))
                .findFirst().orElse(null);
    }
}
