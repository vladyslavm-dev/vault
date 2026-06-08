INSERT INTO workspaces (id, is_demo)
VALUES ('TEMPLATE', false);

-- Template system user (custodian for template assets). Never deleted by janitor.
INSERT INTO users (id, email, password_hash, display_name, role, workspace_id, is_demo, active)
VALUES ('00000000-0000-0000-0000-000000000001', 'system@vault.internal', 'NOLOGIN', 'System', 'ADMIN', 'TEMPLATE', false, true);

-- 24 template assets. Each demo workspace clones a random subset from this pool.
INSERT INTO assets (id, name, description, category, reference_id, estimated_value, status, custodian_id, home_location, workspace_id, version) VALUES
('10000000-0000-0000-0000-000000000001', 'Access Badge Set', 'Unissued staff badges', 'CREDENTIAL', 'TPL-00000001', NULL, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'Information Security', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000002', 'Recovery Key Pack', 'Sealed recovery keys', 'CREDENTIAL', 'TPL-00000002', NULL, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'Information Security', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000003', 'Admin Access Token', 'Hardware token for privileged access', 'CREDENTIAL', 'TPL-00000003', NULL, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'Information Security', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000004', 'Engineer Laptop', 'Encrypted laptop for new engineers', 'HARDWARE', 'TPL-00000004', NULL, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'Software Engineering', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000005', 'Signing Token', 'Hardware key for releases', 'CREDENTIAL', 'TPL-00000005', NULL, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'Software Engineering', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000006', 'Test Phone', 'Sandboxed phone for app testing', 'EQUIPMENT', 'TPL-00000006', NULL, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'Software Engineering', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000007', 'Neural Processor', 'Pre-production accelerator chip', 'PROTOTYPE', 'TPL-00000007', NULL, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'R&D Hardware Lab', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000008', 'Processor Test Board', 'Validation board for chip tests', 'PROTOTYPE', 'TPL-00000008', NULL, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'R&D Hardware Lab', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000009', 'Chip Sample Tray', 'Processor samples for lab review', 'HARDWARE', 'TPL-00000009', NULL, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'R&D Hardware Lab', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000010', 'Memory Upgrade Kit', 'Spare memory for rack systems', 'HARDWARE', 'TPL-00000010', NULL, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'Server Room', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000011', 'Core Switch', 'Core network switch', 'HARDWARE', 'TPL-00000011', NULL, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'Server Room', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000012', 'Storage Node', 'Flash storage expansion unit', 'HARDWARE', 'TPL-00000012', NULL, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'Server Room', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000013', 'Gold Reserve Bar', 'Reserve asset under custody', 'FINANCIAL', 'TPL-00000013', 125000.00, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'Finance Unit', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000014', 'Treasury Bond File', 'Treasury bond records', 'FINANCIAL', 'TPL-00000014', 86000.00, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'Finance Unit', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000015', 'Escrow Packet', 'Sealed escrow records', 'FINANCIAL', 'TPL-00000015', 24000.00, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'Finance Unit', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000016', 'Evidence Drive', 'Evidence snapshot for active case', 'HARDWARE', 'TPL-00000016', NULL, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'Legal Counsel', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000017', 'Patent Filing Packet', 'Schematics pending filing', 'EQUIPMENT', 'TPL-00000017', NULL, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'Legal Counsel', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000018', 'Audit Token', 'Hardware token for audit access', 'CREDENTIAL', 'TPL-00000018', NULL, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'Legal Counsel', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000019', 'Backup Tape', 'Offline backup tape for retention', 'HARDWARE', 'TPL-00000019', NULL, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'Secure Archives', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000020', 'Archive Drive', 'Solid-state archive snapshot drive', 'HARDWARE', 'TPL-00000020', NULL, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'Secure Archives', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000021', 'Escrow Binder', 'Release records under seal', 'EQUIPMENT', 'TPL-00000021', NULL, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'Secure Archives', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000022', 'Pre-release Mockup', 'Unreleased unit for studio shoots', 'PROTOTYPE', 'TPL-00000022', NULL, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'Marketing Studio', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000023', 'Campaign Drive', 'Source media for launch', 'HARDWARE', 'TPL-00000023', NULL, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'Marketing Studio', 'TEMPLATE', 0),
('10000000-0000-0000-0000-000000000024', 'Event Pass Batch', 'Encrypted passes for invited guests', 'CREDENTIAL', 'TPL-00000024', NULL, 'ACTIVE', '00000000-0000-0000-0000-000000000001', 'Marketing Studio', 'TEMPLATE', 0);
