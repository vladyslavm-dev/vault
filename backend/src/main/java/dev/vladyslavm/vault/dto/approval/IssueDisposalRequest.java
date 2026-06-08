package dev.vladyslavm.vault.dto.approval;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record IssueDisposalRequest(
        @NotBlank(message = "Reason is required")
        @Size(max = 200, message = "Reason must not exceed 200 characters")
        String reason
) {}
