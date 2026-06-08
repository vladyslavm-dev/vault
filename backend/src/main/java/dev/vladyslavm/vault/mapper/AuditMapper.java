package dev.vladyslavm.vault.mapper;

import dev.vladyslavm.vault.dto.audit.AuditEntryResponse;
import dev.vladyslavm.vault.model.AuditEntry;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface AuditMapper {

    @Mapping(target = "action", expression = "java(entry.getAction().name())")
    @Mapping(target = "details", source = "entry.description")
    @Mapping(target = "userName", source = "userName")
    @Mapping(target = "valid", constant = "true")
    AuditEntryResponse toResponse(AuditEntry entry, String userName);
}
