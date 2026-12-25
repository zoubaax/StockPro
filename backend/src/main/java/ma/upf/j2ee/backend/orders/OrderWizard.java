package ma.upf.j2ee.backend.orders;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.*;
import jakarta.enterprise.context.SessionScoped;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import ma.upf.j2ee.backend.catalog.CatalogException;
import ma.upf.j2ee.backend.security.*;

import java.io.Serializable;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static ma.upf.j2ee.backend.orders.Orders.*;

@Stateful
@SessionScoped
@RolesAllowed("CLIENT")
@TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
@AccessTimeout(value = 10, unit = TimeUnit.SECONDS)
public class OrderWizard implements Serializable {
    @EJB private OrderService orders;
    @EJB private AccessService access;

    private long userId;
    private long clientId;
    private Basket basket;
    private Review review;

    public Basket select(@Valid @NotNull Selection selection) {
        var user = access.current();
        basket = orders.prepare(selection);
        userId = user.id();
        clientId = user.clientId();
        review = null;
        return basket;
    }

    public Review review(@Valid @NotNull Delivery delivery) {
        verify(delivery.token());
        // Each review replaces the previous revision, including in another browser tab.
        basket = new Basket(UUID.randomUUID(), basket.warehouseId(), basket.warehouse(), basket.lines());
        review = new Review(basket, delivery.address(), delivery.carrier().strip());
        return review;
    }

    public Summary confirm(@Valid @NotNull Confirmation input) {
        verify(input.token());
        if (review == null) throw new CatalogException(409, "Review the delivery details before submitting.");
        var saved = orders.submit(review);
        basket = null;
        review = null;
        return saved;
    }

    public void discard(@Valid @NotNull Confirmation input) {
        verify(input.token());
        basket = null;
        review = null;
    }

    private void verify(UUID token) {
        var user = access.current();
        if (basket == null || !basket.token().equals(token)) {
            throw new CatalogException(409, "This draft has changed or expired. Start a new order.");
        }
        if (user.id() != userId || user.clientId() == null || user.clientId() != clientId) throw new AccessDenied();
    }
}
