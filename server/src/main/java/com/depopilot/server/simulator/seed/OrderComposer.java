package com.depopilot.server.simulator.seed;

import com.depopilot.server.simulator.seed.SeedCatalog.Size;
import com.depopilot.server.simulator.seed.SeedData.LineSeed;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Rastgele ama deterministik sipariş kalemi üretir. Hem seed hem de çalışma zamanındaki sipariş üretici
 * aynı dağılımı kullanır: kalemlerin çoğu küçük ürün, bir kısmı hacimli ürün.
 */
public final class OrderComposer {

    /** Ürünün kimliği ve boyut sınıfı. */
    public record ProductRef(long id, Size size) {
    }

    private final Map<Size, List<ProductRef>> bySize = new EnumMap<>(Size.class);

    public OrderComposer(List<ProductRef> products) {
        for (Size size : Size.values()) {
            bySize.put(size, products.stream().filter(p -> p.size() == size).toList());
        }
    }

    /** Hacme göre boyut sınıfı (çalışma zamanında şablon bilgisi olmadığında). */
    public static Size sizeOf(double volumeM3) {
        if (volumeM3 >= 0.05) {
            return Size.LARGE;
        }
        return volumeM3 >= 0.005 ? Size.MEDIUM : Size.SMALL;
    }

    public List<LineSeed> compose(Random random) {
        int lineCount = pickLineCount(random);
        List<LineSeed> lines = new ArrayList<>(lineCount);
        Set<Long> used = new HashSet<>();
        int attempts = 0;
        while (lines.size() < lineCount && attempts++ < 20) {
            Size size = pickSize(random);
            List<ProductRef> candidates = bySize.get(size);
            if (candidates.isEmpty()) {
                continue;
            }
            ProductRef product = candidates.get(random.nextInt(candidates.size()));
            if (used.add(product.id())) {
                lines.add(new LineSeed(product.id(), pickQuantity(random, size)));
            }
        }
        return lines;
    }

    private static int pickLineCount(Random random) {
        double r = random.nextDouble();
        if (r < 0.45) {
            return 1;
        }
        if (r < 0.75) {
            return 2;
        }
        return r < 0.92 ? 3 : 4;
    }

    /** Kalemlerin yaklaşık %45'i küçük, %20'si orta, %35'i hacimli ürün (bölge deposu sevkiyat profili). */
    private static Size pickSize(Random random) {
        double r = random.nextDouble();
        if (r < 0.45) {
            return Size.SMALL;
        }
        return r < 0.65 ? Size.MEDIUM : Size.LARGE;
    }

    private static int pickQuantity(Random random, Size size) {
        return switch (size) {
            case SMALL -> 1 + random.nextInt(3);
            case MEDIUM -> 1 + random.nextInt(2);
            case LARGE -> 1;
        };
    }
}
