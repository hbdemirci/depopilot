package com.depopilot.server.planning;

import java.time.LocalDate;
import java.util.List;

/**
 * Sevkiyat planı önerisi isteği.
 *
 * @param cities       planlanacak şehirler (büyük/küçük harf ve Türkçe karakter duyarsız; "İzmir, Manisa" de olur)
 * @param deliveryDate teslim tarihi; teslim tarihi bu güne kadar olan yeni siparişler planlanır
 * @param vehicles     isteğe bağlı araç plakaları ya da kimlikleri; boşsa tüm müsait araçlar
 */
public record ProposePlanCommand(List<String> cities, LocalDate deliveryDate, List<String> vehicles) {

    public ProposePlanCommand {
        cities = cities == null ? List.of() : List.copyOf(cities);
        vehicles = vehicles == null ? List.of() : List.copyOf(vehicles);
    }
}
