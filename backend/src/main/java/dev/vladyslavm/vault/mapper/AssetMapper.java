package dev.vladyslavm.vault.mapper;

import dev.vladyslavm.vault.dto.asset.AssetDetailResponse;
import dev.vladyslavm.vault.dto.asset.AssetResponse;
import dev.vladyslavm.vault.dto.audit.AuditEntryResponse;
import dev.vladyslavm.vault.model.Asset;
import dev.vladyslavm.vault.service.AssetLocationPolicy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring", imports = AssetLocationPolicy.class)
public interface AssetMapper {

    @Mapping(target = "category", expression = "java(asset.getCategory().name())")
    @Mapping(target = "status", expression = "java(asset.getStatus().name())")
    @Mapping(target = "displayLocation", expression = "java(AssetLocationPolicy.displayLocationFor(asset.getStatus(), asset.getHomeLocation()))")
    @Mapping(target = "custodianActive", source = "custodianActive")
    AssetResponse toResponse(Asset asset, Boolean custodianActive);

    @Mapping(target = "category", expression = "java(asset.getCategory().name())")
    @Mapping(target = "status", expression = "java(asset.getStatus().name())")
    @Mapping(target = "displayLocation", expression = "java(AssetLocationPolicy.displayLocationFor(asset.getStatus(), asset.getHomeLocation()))")
    @Mapping(target = "custodianId", source = "custodianId")
    @Mapping(target = "custodianName", source = "custodianName")
    @Mapping(target = "custodianActive", source = "custodianActive")
    @Mapping(target = "recentAuditEntries", source = "recentAuditEntries")
    AssetDetailResponse toDetailResponse(Asset asset, java.util.UUID custodianId, String custodianName,
                                         Boolean custodianActive,
                                         List<AuditEntryResponse> recentAuditEntries);
}
