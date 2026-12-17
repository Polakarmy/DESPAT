package cfers.bootstrap;

/*
 * OWNER: P6 - Calendar, Reports and Integration (Adapter + Facade)
 * STATUS: empty - to be written by P6.
 *
 * Write this part like P2 does: ONE file with `public class Integration { ... }`, and every class below as a
 * public static nested class inside it (other code then writes Integration.ClassName).
 * Each of the 13 names below used to be its own file. Keep the exact names so the team plan still matches.
 * (A nested interface or enum is fine where it fits better than a class.)
 *
 * 1. ADAPTER
 *      - CalendarProvider
 *      - CalendarEvent
 *      - GoogleJsonCalendarAdapter
 *      - OutlookCsvCalendarAdapter
 *      - IcsCalendarAdapter
 *      - MockGoogleCalendarApi
 *      - MockOutlookApi
 *      - MockIcsApi
 * 2. Decorators that use the calendar and the report
 *      - CalendarSyncReservationService
 *      - UtilizationReservationService
 * 3. Reports
 *      - UtilizationReport
 * 4. FACADE (bonus) and bootstrap
 *      - CampusFacilitiesFacade
 *      - SystemBootstrap
 *
 * See README.md (team map and seams) and docs/pattern_table.md for what this part must do.
 */
