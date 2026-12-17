package cfers.approval;

/*
 * OWNER: P4 - Approval and Check-In (Strategy: approval routes)
 * STATUS: empty - to be written by P4.
 *
 * Write this part like P2 does: ONE file with `public class Approval { ... }`, and every class below as a
 * public static nested class inside it (other code then writes Approval.ClassName).
 * Each of the 10 names below used to be its own file. Keep the exact names so the team plan still matches.
 * (A nested interface or enum is fine where it fits better than a class.)
 *
 * 1. STRATEGY (approval routes)
 *      - ApprovalRouteStrategy
 *      - NoApprovalRoute
 *      - AdminOnlyRoute
 *      - LabRoute
 *      - EquipmentRoute
 * 2. Workflow and check-in
 *      - ApprovalStep
 *      - PendingQueue
 *      - ApprovalWorkflowService
 *      - CheckInService
 *      - NoShowMonitor
 *
 * See README.md (team map and seams) and docs/pattern_table.md for what this part must do.
 */
