package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.service.VaultCopyFormatter;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VaultCopyFormatterTest {

    @Test
    void notificationBodies_followAssetFirstPattern() {
        assertEquals("Escrow Packet — disposal requested by Manager_demo",
                VaultCopyFormatter.notificationApprovalRequested("Escrow Packet", "Manager_demo"));
        assertEquals("Escrow Packet — approved by Auditor_demo",
                VaultCopyFormatter.notificationApprovalGranted("Escrow Packet", "Auditor_demo"));
        assertEquals("Escrow Packet — rejected by Auditor_demo: Incomplete evidence",
                VaultCopyFormatter.notificationApprovalRejected("Escrow Packet", "Auditor_demo", "Incomplete evidence"));
        assertEquals("Signing Token — from Custodian 1_demo",
                VaultCopyFormatter.notificationTransferRequested("Signing Token", "Custodian 1_demo"));
        assertEquals("Signing Token — accepted by Custodian 2_demo",
                VaultCopyFormatter.notificationTransferCompleted("Signing Token", "Custodian 2_demo"));
        assertEquals("Signing Token — rejected by Custodian 2_demo",
                VaultCopyFormatter.notificationTransferRejected("Signing Token", "Custodian 2_demo"));
        assertEquals("Recovery Key Pack — reported by Custodian 2_demo: Broken seal",
                VaultCopyFormatter.notificationIssueReported("Recovery Key Pack", "Custodian 2_demo", "Broken seal"));
        assertEquals("Recovery Key Pack — rejected by Manager_demo",
                VaultCopyFormatter.notificationIssueReportRejected("Recovery Key Pack", "Manager_demo"));
        assertEquals("Escrow Packet — requested by Manager_demo",
                VaultCopyFormatter.notificationPendingDisposal("Escrow Packet", "Manager_demo"));
        assertEquals("Escrow Packet — approved by Auditor_demo",
                VaultCopyFormatter.notificationAssetDisposed("Escrow Packet", "Auditor_demo"));
        assertEquals("Hash mismatch detected in the audit trail.",
                VaultCopyFormatter.notificationIntegrityAlert());
    }

    @Test
    void auditDetails_followNormalizedPatterns() {
        assertEquals("Campaign Drive", VaultCopyFormatter.auditCreated("Campaign Drive"));
        assertEquals("Campaign Drive — assigned to Custodian 2_demo",
                VaultCopyFormatter.auditAssigned("Campaign Drive", "Custodian 2_demo"));
        assertEquals("Campaign Drive — reassigned from Former Employee to Custodian 2_demo",
                VaultCopyFormatter.auditReassigned("Campaign Drive", "Former Employee", "Custodian 2_demo"));
        assertEquals("Campaign Drive — unassigned to Vault from Former Employee",
                VaultCopyFormatter.auditUnassigned("Campaign Drive", "Former Employee"));
        assertEquals("Campaign Drive — details updated",
                VaultCopyFormatter.auditMetadataUpdated("Campaign Drive"));
        assertEquals("Signing Token — to Custodian 2_demo",
                VaultCopyFormatter.auditTransferInitiated("Signing Token", "Custodian 2_demo"));
        assertEquals("Signing Token — from Custodian 1_demo",
                VaultCopyFormatter.auditTransferAccepted("Signing Token", "Custodian 1_demo"));
        assertEquals("Signing Token — from Custodian 1_demo",
                VaultCopyFormatter.auditTransferRejected("Signing Token", "Custodian 1_demo"));
        assertEquals("Recovery Key Pack — Broken seal",
                VaultCopyFormatter.auditIssueReported("Recovery Key Pack", "Broken seal"));
        assertEquals("Escrow Packet — Retention expired",
                VaultCopyFormatter.auditDisposalRequested("Escrow Packet", "Retention expired"));
        assertEquals("Escrow Packet — disposal approved",
                VaultCopyFormatter.auditDisposalApproved("Escrow Packet"));
        assertEquals("Escrow Packet — disposal rejected: Incomplete evidence",
                VaultCopyFormatter.auditDisposalRejected("Escrow Packet", "Incomplete evidence"));
        assertEquals("Recovery Key Pack — issue report rejected",
                VaultCopyFormatter.auditIssueRejected("Recovery Key Pack"));
        assertEquals("Escrow Packet", VaultCopyFormatter.auditDisposed("Escrow Packet"));
    }
}
