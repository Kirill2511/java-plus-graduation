package ru.practicum.ewm.user.service;

import ru.practicum.ewm.user.dto.NewUserRequest;
import ru.practicum.ewm.user.dto.UserDto;
import ru.practicum.ewm.user.dto.UserShortDto;

import java.util.List;

public interface UserService {

    UserDto addUser(NewUserRequest request);

    List<UserDto> getUsers(List<Long> ids, int from, int size);

    UserDto getUserById(Long userId);

    List<UserShortDto> getUserShorts(List<Long> ids);

    void deleteUser(long userId);
}
