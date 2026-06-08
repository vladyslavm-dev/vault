package dev.vladyslavm.vault.mapper;

import dev.vladyslavm.vault.dto.notification.NotificationResponse;
import dev.vladyslavm.vault.model.Notification;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface NotificationMapper {

    @Mapping(target = "message", source = "notification.body")
    @Mapping(target = "type", expression = "java(notification.getType().name())")
    @Mapping(target = "openable", source = "openable")
    @Mapping(target = "resolutionState", source = "resolutionState")
    @Mapping(target = "targetType", source = "targetType")
    NotificationResponse toResponse(Notification notification, boolean openable, String resolutionState, String targetType);
}
