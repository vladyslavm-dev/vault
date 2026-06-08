package dev.vladyslavm.vault.mapper;

import dev.vladyslavm.vault.dto.approval.ApprovalResponse;
import dev.vladyslavm.vault.model.ApprovalRequest;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface ApprovalMapper {

    @Mapping(target = "type", expression = "java(request.getType().name())")
    @Mapping(target = "status", expression = "java(request.getStatus().name())")
    @Mapping(target = "assetName", source = "assetName")
    @Mapping(target = "initiatorName", source = "initiatorName")
    @Mapping(target = "approverName", source = "approverName")
    ApprovalResponse toResponse(ApprovalRequest request, String assetName,
                                String initiatorName, String approverName);
}
