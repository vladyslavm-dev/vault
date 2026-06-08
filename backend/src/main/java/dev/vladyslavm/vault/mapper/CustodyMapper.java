package dev.vladyslavm.vault.mapper;

import dev.vladyslavm.vault.dto.custody.TransferResponse;
import dev.vladyslavm.vault.model.CustodyTransfer;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface CustodyMapper {

    @Mapping(target = "status", expression = "java(transfer.getStatus().name())")
    @Mapping(target = "assetName", source = "assetName")
    @Mapping(target = "fromCustodianName", source = "fromCustodianName")
    @Mapping(target = "toCustodianName", source = "toCustodianName")
    TransferResponse toResponse(CustodyTransfer transfer, String assetName,
                                String fromCustodianName, String toCustodianName);
}
