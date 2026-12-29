package ma.upf.j2ee.backend.portal;

import jakarta.ejb.EJB;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.io.Serializable;
import java.util.List;
import ma.upf.j2ee.backend.catalog.CatalogException;
import ma.upf.j2ee.backend.receiving.Receiving.*;
import ma.upf.j2ee.backend.receiving.ReceptionService;
import ma.upf.j2ee.backend.security.AccessDenied;

@WebServlet("/internal/receiving")
public class ReceivingPortal extends HttpServlet {
    @EJB private ReceptionService receiving;

    private record SavedCheck(long id, int received, int rejected, String reason) implements Serializable {
        Check check() { return new Check(id, received, rejected, reason); }
    }
    private record SavedPlacement(long line, long location, String path, int quantity) implements Serializable {
        Placement placement() { return new Placement(line, location, path, quantity); }
    }
    private record Draft(long id, String token, List<SavedCheck> checks, List<SavedPlacement> plan) implements Serializable {}

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {
        if (!authorize(req, res)) return;
        var lang = req.getParameter("lang");
        if ("fr".equals(lang) || "en".equals(lang)) req.getSession().setAttribute("portalLanguage", lang);
        else if (req.getSession().getAttribute("portalLanguage") == null)
            req.getSession().setAttribute("portalLanguage", "fr".equals(req.getLocale().getLanguage()) ? "fr" : "en");
        try {
            req.setAttribute("canInspect", canInspect(req));
            if (req.getParameter("id") != null) {
                if (!canInspect(req)) throw new AccessDenied();
                req.setAttribute("receipt", receiving.inspection(Long.parseLong(req.getParameter("id"))));
            } else {
                boolean completed = "true".equals(req.getParameter("completed"));
                int page = req.getParameter("page") == null ? 0 : Integer.parseInt(req.getParameter("page"));
                req.setAttribute("rows", receiving.list(completed, page, null));
                req.setAttribute("page", page);
                req.setAttribute("completed", completed);
            }
            render(req, res);
        } catch (AccessDenied e) {
            res.sendError(403);
        } catch (NumberFormatException e) {
            res.sendError(400);
        } catch (CatalogException e) {
            res.sendError(e.status());
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {
        if (!authorize(req, res)) return;
        if (!canInspect(req)) { res.sendError(403); return; }
        try {
            long id = Long.parseLong(req.getParameter("id"));
            Receipt receipt = receiving.inspection(id);
            req.setAttribute("receipt", receipt);
            var session = req.getSession();
            if ("confirm".equals(req.getParameter("action"))) {
                if (!(session.getAttribute("portalInspection") instanceof Draft draft) || draft.id() != id
                        || !draft.token().equals(req.getParameter("draft")))
                    throw new CatalogException(409, "Review the putaway plan again.");
                session.removeAttribute("portalInspection");
                receiving.confirm(id, new Inspection(draft.checks().stream().map(SavedCheck::check).toList(),
                        draft.plan().stream().map(SavedPlacement::placement).toList()));
                res.sendRedirect(req.getContextPath() + "/internal/receiving?completed=true");
                return;
            }
            if (!"preview".equals(req.getParameter("action"))) { res.sendError(400); return; }
            session.removeAttribute("portalInspection");
            var checks = receipt.lines().stream().map(line -> new SavedCheck(line.id(),
                    Integer.parseInt(req.getParameter("received-" + line.id())),
                    Integer.parseInt(req.getParameter("rejected-" + line.id())),
                    req.getParameter("reason-" + line.id()))).toList();
            var plan = receiving.suggest(id, new Inspection(checks.stream().map(SavedCheck::check).toList(), null));
            String token = java.util.UUID.randomUUID().toString();
            session.setAttribute("portalInspection", new Draft(id, token, checks, plan.stream().map(p ->
                    new SavedPlacement(p.lineId(), p.locationId(), p.path(), p.quantity())).toList()));
            req.setAttribute("draftToken", token);
            req.setAttribute("plan", plan);
            req.setAttribute("checks", checks.stream().map(SavedCheck::check).toList());
            render(req, res);
        } catch (AccessDenied e) {
            res.sendError(403);
        } catch (IllegalArgumentException | jakarta.validation.ConstraintViolationException e) {
            res.setStatus(400);
            req.setAttribute("invalidCounts", true);
            render(req, res);
        } catch (CatalogException e) {
            res.setStatus(e.status());
            req.setAttribute("error", e.getMessage());
            render(req, res);
        }
    }

    private boolean authorize(HttpServletRequest req, HttpServletResponse res) throws IOException {
        if (req.getUserPrincipal() == null) {
            if (!"GET".equals(req.getMethod())) { res.sendError(401); return false; }
            req.getSession().setAttribute("returnToWarehousePortal", true);
            res.sendRedirect(req.getContextPath() + "/login");
            return false;
        }
        if (canInspect(req) || req.isUserInRole("ADMIN")) return true;
        res.sendError(403);
        return false;
    }

    private boolean canInspect(HttpServletRequest req) {
        return req.isUserInRole("CHEF_ENTREPOT") || req.isUserInRole("PREPARATEUR");
    }

    private void render(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {
        try (var entry = getServletContext().getResourceAsStream("/index.html")) {
            if (entry != null) {
                var html = new String(entry.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                var sheet = java.util.regex.Pattern.compile("href=\"\\./(assets/[^\"]+\\.css)\"").matcher(html);
                if (sheet.find()) req.setAttribute("portalStyles", "/" + sheet.group(1));
            }
        }
        req.getRequestDispatcher("/WEB-INF/portal/receiving.jsp").forward(req, res);
    }
}
