package dev.vladyslavm.vault.service;

public final class VaultCopyFormatter {

    private VaultCopyFormatter() {
    }

    public static String notificationApprovalRequested(String assetName, String managerName) {
        return assetName + " — disposal requested by " + managerName;
    }

    public static String notificationApprovalGranted(String assetName, String approverName) {
        return assetName + " — approved by " + approverName;
    }

    public static String notificationApprovalRejected(String assetName, String approverName, String reason) {
        return assetName + " — rejected by " + approverName + ": " + reason;
    }

    public static String notificationTransferRequested(String assetName, String fromCustodianName) {
        return assetName + " — from " + fromCustodianName;
    }

    public static String notificationTransferCompleted(String assetName, String receivingCustodianName) {
        return assetName + " — accepted by " + receivingCustodianName;
    }

    public static String notificationTransferRejected(String assetName, String receivingCustodianName) {
        return assetName + " — rejected by " + receivingCustodianName;
    }

    public static String notificationIssueReported(String assetName, String custodianName, String reason) {
        return assetName + " — reported by " + custodianName + ": " + reason;
    }

    public static String notificationIssueReportRejected(String assetName, String vaultManagerName) {
        return assetName + " — rejected by " + vaultManagerName;
    }

    public static String notificationPendingDisposal(String assetName, String vaultManagerName) {
        return assetName + " — requested by " + vaultManagerName;
    }

    public static String notificationAssetDisposed(String assetName, String approverName) {
        return assetName + " — approved by " + approverName;
    }

    public static String notificationIntegrityAlert() {
        return "Hash mismatch detected in the audit trail.";
    }

    public static String auditCreated(String assetName) {
        return assetName;
    }

    public static String auditAssigned(String assetName, String custodianName) {
        return assetName + " — assigned to " + custodianName;
    }

    public static String auditReassigned(String assetName, String fromCustodianName, String toCustodianName) {
        return assetName + " — reassigned from " + fromCustodianName + " to " + toCustodianName;
    }

    public static String auditUnassigned(String assetName, String fromCustodianName) {
        return assetName + " — unassigned to Vault from " + fromCustodianName;
    }

    public static String auditMetadataUpdated(String assetName) {
        return assetName + " — details updated";
    }

    public static String auditTransferInitiated(String assetName, String toCustodianName) {
        return assetName + " — to " + toCustodianName;
    }

    public static String auditTransferAccepted(String assetName, String fromCustodianName) {
        return assetName + " — from " + fromCustodianName;
    }

    public static String auditTransferRejected(String assetName, String fromCustodianName) {
        return assetName + " — from " + fromCustodianName;
    }

    public static String auditIssueReported(String assetName, String reason) {
        return assetName + " — " + reason;
    }

    public static String auditDisposalRequested(String assetName, String reason) {
        return assetName + " — " + reason;
    }

    public static String auditDisposalApproved(String assetName) {
        return assetName + " — disposal approved";
    }

    public static String auditDisposalRejected(String assetName, String reason) {
        return assetName + " — disposal rejected: " + reason;
    }

    public static String auditGenericRequestRejected(String assetName, String reason) {
        return assetName + " — request rejected: " + reason;
    }

    public static String auditIssueRejected(String assetName) {
        return assetName + " — issue report rejected";
    }

    public static String auditDisposed(String assetName) {
        return assetName;
    }
}
