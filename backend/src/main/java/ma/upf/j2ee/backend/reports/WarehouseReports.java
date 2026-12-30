package ma.upf.j2ee.backend.reports;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.EJB;
import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import ma.upf.j2ee.backend.billing.BillingResource;
import ma.upf.j2ee.backend.catalog.CatalogException;
import ma.upf.j2ee.backend.security.AccessDenied;
import ma.upf.j2ee.backend.security.AccessService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Stateless
@RolesAllowed({"ADMIN", "CHEF_ENTREPOT"})
public class WarehouseReports {
    private static final ZoneId ZONE = ZoneId.of("Africa/Casablanca");
    @EJB private AccessService access;
    @EJB private BillingResource billing;
    @PersistenceContext(unitName = "stockpro") private EntityManager em;

    public record Option(long id, String label) {}
    public record Options(List<Option> warehouses, List<Option> clients, List<Option> families,
                          LocalDate from, LocalDate to) {}
    public record Metric(String label, BigDecimal value, String unit, String definition) {}
    public record Day(LocalDate date, long pickedLines, long putaways, long shipments) {}
    public record Report(LocalDate from, LocalDate to, String warehouse, String client, String family,
                         List<Metric> metrics, List<Day> activity) {}

    public Options options() {
        return options(access.current());
    }

    public Report report(Long warehouse, Long client, Long family, LocalDate from, LocalDate to) {
        var caller = access.current();
        var options = options(caller);
        LocalDate first = from == null ? options.from() : from;
        LocalDate last = to == null ? options.to() : to;
        if (last.isBefore(first) || last.isAfter(options.to()) || ChronoUnit.DAYS.between(first, last) >= 366) {
            throw new CatalogException(400, "Choose a period of up to 366 days ending by today.");
        }

        String warehouseName = warehouse == null ? "All accessible warehouses" : options.warehouses().stream()
                .filter(site -> site.id() == warehouse).map(Option::label).findFirst().orElseThrow(AccessDenied::new);
        String clientName = label(options.clients(), client, "All clients");
        String familyName = label(options.families(), family, "All families");
        List<Long> sites = warehouse == null ? options.warehouses().stream().map(Option::id).toList() : List.of(warehouse);
        if (sites.isEmpty()) sites = List.of(0L);
        Instant start = first.atStartOfDay(ZONE).toInstant();
        Instant end = last.plusDays(1).atStartOfDay(ZONE).toInstant();
        Object[] stock = (Object[]) query(ReportQueries.STOCK, sites, client, family, start, end).getSingleResult();
        List<?> activityRows = query(ReportQueries.ACTIVITY, sites, client, family, start, end).getResultList();
        var detail = (Object[]) activityRows.getFirst();
        var activity = activityRows.stream().map(value -> (Object[]) value).filter(row -> row[0] != null)
                .map(row -> new Day(LocalDate.parse(row[0].toString()), count(row[1]), count(row[2]), count(row[3]))).toList();

        BigDecimal revenue = null;
        String revenueDefinition = "Client-level billing. Available to administrators across all warehouses and families.";
        if (caller.roles().contains("ADMIN") && warehouse == null && family == null) {
            revenueDefinition = "Invoices issued less credit notes issued during the period.";
            try {
                revenue = billing.reportRevenue(client, start, end);
            } catch (CatalogException failure) {
                if (failure.status() != 503) throw failure;
                revenueDefinition = "Billing is temporarily unavailable.";
            }
        }

        return new Report(first, last, warehouseName, clientName, familyName, List.of(
                new Metric("Location occupancy", ratio(count(stock[1]) * 100, decimal(stock[2])), "%",
                        "Current snapshot. Locations holding matching stock as a share of unblocked locations."),
                new Metric("Picked lines per hour", ratio(count(detail[4]), decimal(detail[5])), "lines/h",
                        "Completed lines per elapsed hour in closed picking waves. Mixed waves contribute their full elapsed time."),
                new Metric("Picking discrepancy rate", ratio(count(detail[7]) * 100, decimal(detail[6])), "%",
                        "Share of checked parcels with more than 5% weight deviation."),
                new Metric("Putaway delay", rounded(detail[8]), "h",
                        "Average from scheduled dock start to completed putaway for receipts with a dock slot."),
                new Metric("Stock turnover", ratio(count(stock[5]), decimal(stock[3]).add(decimal(stock[4])).divide(BigDecimal.valueOf(2))), "×",
                        "Stock issues divided by the average opening and closing balance reconstructed from movements."),
                new Metric("Net billed revenue", revenue, "MAD", revenueDefinition)
        ), activity);
    }

    private Options options(AccessService.Identity caller) {
        var warehousesQuery = em.createNativeQuery("select id,code || ' - ' || nom from entrepot"
                + (caller.roles().contains("ADMIN") ? "" : " where id in (:assigned)") + " order by code");
        if (!caller.roles().contains("ADMIN")) {
            warehousesQuery.setParameter("assigned", caller.warehouseIds().isEmpty() ? List.of(0L) : caller.warehouseIds());
        }
        List<Option> warehouses = optionsFrom(warehousesQuery);
        var clientsQuery = em.createNativeQuery("select id,raison_sociale from client"
                + (caller.roles().contains("ADMIN") ? "" : """
                 where id in (
                    select client_id from reception where entrepot_id in (:assigned)
                    union select client_id from commande_sortie where entrepot_id in (:assigned)
                    union select a.client_id from stock s join lot l on l.id=s.lot_id join article a on a.id=l.article_id
                    join emplacement e on e.id=s.emplacement_id join allee aa on aa.id=e.allee_id
                    join zone z on z.id=aa.zone_id where z.entrepot_id in (:assigned)
                )""") + " order by raison_sociale");
        if (!caller.roles().contains("ADMIN")) {
            clientsQuery.setParameter("assigned", caller.warehouseIds().isEmpty() ? List.of(0L) : caller.warehouseIds());
        }
        LocalDate today = LocalDate.now(ZONE);
        return new Options(warehouses, optionsFrom(clientsQuery),
                optionsFrom(em.createNativeQuery("select id,libelle from famille_article order by libelle")),
                today.minusDays(29), today);
    }

    private List<Option> optionsFrom(Query query) {
        List<?> rows = query.getResultList();
        return rows.stream().map(value -> (Object[]) value)
                .map(row -> new Option(count(row[0]), (String) row[1])).toList();
    }

    private Query query(String sql, List<Long> sites, Long client, Long family, Instant start, Instant end) {
        return em.createNativeQuery(ReportQueries.SCOPE + sql)
                .setParameter("sites", sites).setParameter("client", client).setParameter("family", family)
                .setParameter("start", start).setParameter("end", end);
    }

    private static String label(List<Option> options, Long id, String all) {
        return id == null ? all : options.stream().filter(option -> option.id() == id)
                .map(Option::label).findFirst().orElseThrow(() -> new CatalogException(400, "Invalid report filter."));
    }

    private static long count(Object value) {
        return ((Number) value).longValue();
    }

    private static BigDecimal decimal(Object value) {
        return value == null ? null : new BigDecimal(value.toString());
    }

    private static BigDecimal rounded(Object value) {
        return value == null ? null : decimal(value).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal ratio(long numerator, BigDecimal denominator) {
        return denominator == null || denominator.signum() <= 0 ? null
                : BigDecimal.valueOf(numerator).divide(denominator, 2, RoundingMode.HALF_UP);
    }
}
