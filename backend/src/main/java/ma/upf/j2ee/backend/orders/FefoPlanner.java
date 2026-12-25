package ma.upf.j2ee.backend.orders;

import ma.upf.j2ee.backend.catalog.CatalogException;
import ma.upf.j2ee.backend.domain.*;
import java.time.LocalDate;
import java.util.*;

final class FefoPlanner {
    private FefoPlanner() {}

    record Allocation(LigneCommande line, Stock stock, int units) {}

    private static final Comparator<Stock> PRIORITY = Comparator
            .comparing((Stock s) -> s.getLot().getDluo(), Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(s -> s.getLot().getId())
            .thenComparing(s -> s.getEmplacement().getId());

    static List<Allocation> plan(List<LigneCommande> lines, List<Stock> candidates, LocalDate today) {
        var byArticle = new HashMap<Long, List<Stock>>();
        for (var stock : candidates) {
            if (stock.getDisponible() <= 0 || !eligible(stock, today)) continue;
            long id = stock.getLot().getArticle().getId();
            byArticle.computeIfAbsent(id, ignored -> new ArrayList<>()).add(stock);
        }
        var result = new ArrayList<Allocation>();
        for (var line : lines) {
            var options = byArticle.getOrDefault(line.getArticle().getId(), new ArrayList<>());
            options.sort(PRIORITY);
            int remaining = line.getQuantite();
            for (var stock : options) {
                int units = Math.min(remaining, stock.getDisponible());
                result.add(new Allocation(line, stock, units));
                remaining -= units;
                if (remaining == 0) break;
            }
            if (remaining > 0) {
                throw new CatalogException(409, line.getReference() + " is short by " + remaining
                        + " units at this warehouse. No stock was reserved.");
            }
        }
        return result;
    }

    static boolean eligible(Stock stock, LocalDate today) {
        var lot = stock.getLot();
        var location = stock.getEmplacement();
        return !location.isBloque() && location.getTypeEmplacement() != TypeEmplacement.SOUS_DOUANE
                && lot.getArticle().getArchiveLe() == null
                && (lot.getDluo() == null || !lot.getDluo().isBefore(today));
    }
}
