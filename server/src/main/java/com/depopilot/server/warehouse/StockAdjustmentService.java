package com.depopilot.server.warehouse;

import com.depopilot.server.approval.ActionHandler;
import com.depopilot.server.approval.ActionType;
import com.depopilot.server.approval.ApprovalRequests;
import com.depopilot.server.approval.PendingAction;
import com.depopilot.server.approval.Requester;
import com.depopilot.server.catalog.Product;
import com.depopilot.server.catalog.ProductRepository;
import com.depopilot.server.common.ConflictException;
import com.depopilot.server.common.InvalidInputException;
import com.depopilot.server.common.NotFoundException;
import com.depopilot.server.common.TextSearch;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stok düzeltme (spec 6.3): talep oluşturur ve onaylandığında {@code ADJUSTMENT} stok hareketi yazar. Talep anında
 * stok değişmez. Düşme yönünde düzeltme, lokasyondaki fiziksel miktarı aşamaz; bekleyen toplama görevlerinin
 * ayırdığı miktar engel değildir (sayım gerçeği yansıtır; görev tamamlanırken stok yetmezse toplayıcıya bildirilir).
 */
@Service
public class StockAdjustmentService implements ActionHandler<StockAdjustmentPayload> {

    static final int MAX_DELTA = 10_000;

    private final ProductRepository products;
    private final LocationRepository locations;
    private final StockRepository stocks;
    private final StockMovementRepository movements;
    private final ApprovalRequests approvals;
    private final Clock clock;

    public StockAdjustmentService(ProductRepository products, LocationRepository locations, StockRepository stocks,
            StockMovementRepository movements, ApprovalRequests approvals, Clock clock) {
        this.products = products;
        this.locations = locations;
        this.stocks = stocks;
        this.movements = movements;
        this.approvals = approvals;
        this.clock = clock;
    }

    /** Açılan düzeltme talebi ve çözümlenmiş parametreleri. */
    public record AdjustmentRequest(PendingAction action, StockAdjustmentPayload payload) {
    }

    /** Düzeltme talebi açar; stok onaylanana kadar değişmez. */
    @Transactional
    public AdjustmentRequest request(String sku, String locationCode, int delta, String reason,
            Requester requester) {
        if (delta == 0) {
            throw new InvalidInputException("Düzeltme miktarı (delta) sıfır olamaz: eklemek için pozitif, düşmek için "
                    + "negatif bir sayı verin.");
        }
        if (Math.abs(delta) > MAX_DELTA) {
            throw new InvalidInputException("Düzeltme miktarı en fazla %d adet olabilir.".formatted(MAX_DELTA));
        }
        String cleanReason = ApprovalRequests.requireReason(reason);
        Product product = products.findBySku(normalize(sku))
                .orElseThrow(() -> new NotFoundException("Ürün bulunamadı: " + sku.trim()));
        Location location = locations.findByCode(normalize(locationCode))
                .orElseThrow(() -> new NotFoundException("Lokasyon bulunamadı: " + locationCode.trim()));
        int current = stocks.findByProductIdAndLocationId(product.getId(), location.getId())
                .map(Stock::getQuantity).orElse(0);
        if (current + delta < 0) {
            throw new InvalidInputException("%s lokasyonunda %s ürününden %d adet var; %d adet düşülemez.".formatted(
                    location.getCode(), product.getSku(), current, -delta));
        }
        String summary = "Stok düzeltme: %s %s, %s lokasyonu, %+d adet (talep anında %d adet).".formatted(
                product.getSku(), product.getName(), location.getCode(), delta, current);
        StockAdjustmentPayload payload = new StockAdjustmentPayload(product.getId(), product.getSku(),
                location.getId(), location.getCode(), delta, cleanReason);
        return new AdjustmentRequest(approvals.create(ActionType.STOCK_ADJUSTMENT, payload, summary, requester),
                payload);
    }

    @Override
    public ActionType type() {
        return ActionType.STOCK_ADJUSTMENT;
    }

    @Override
    public Class<StockAdjustmentPayload> payloadType() {
        return StockAdjustmentPayload.class;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public String approve(StockAdjustmentPayload p, PendingAction action, String approvedBy) {
        Stock stock = stocks.findForUpdateByProductIds(List.of(p.productId())).stream()
                .filter(s -> s.getLocation().getId() == p.locationId())
                .findFirst().orElse(null);
        int before = stock == null ? 0 : stock.getQuantity();
        if (before + p.delta() < 0) {
            throw new ConflictException("Stok düzeltme uygulanamaz: %s lokasyonunda artık %d adet %s var; %d adet "
                    .formatted(p.locationCode(), before, p.sku(), -p.delta()) + "düşülemez. Talebi reddedip yeniden "
                    + "sayım yapın.");
        }
        Product product = products.getReferenceById(p.productId());
        Location location = locations.getReferenceById(p.locationId());
        if (stock == null) {
            stock = stocks.save(new Stock(product, location, 0));
        }
        stock.apply(p.delta());
        movements.save(new StockMovement(product, location, p.delta(), MovementReason.ADJUSTMENT,
                "PA-" + action.getId(), approvedBy, LocalDateTime.now(clock)));
        return "Stok güncellendi: %s / %s %d → %d adet.".formatted(p.locationCode(), p.sku(), before,
                stock.getQuantity());
    }

    private static String normalize(String code) {
        if (!TextSearch.hasText(code)) {
            throw new InvalidInputException("SKU ve lokasyon kodu boş olamaz.");
        }
        return code.trim().toUpperCase(Locale.ROOT);
    }
}
