package dev.vladyslavm.vault.mapper;

import dev.vladyslavm.vault.dto.admin.UserResponse;
import dev.vladyslavm.vault.model.User;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface UserMapper {

    @Mapping(target = "role", expression = "java(user.getRole().name())")
    @Mapping(target = "adminLocked", expression = "java(user.isSystemLocked())")
    UserResponse toResponse(User user);
}
