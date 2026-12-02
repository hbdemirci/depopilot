package com.depopilot.server.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.depopilot.server.common.InvalidInputException;
import com.depopilot.server.fleet.VehicleStatus;
import com.depopilot.server.order.OrderStatus;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class ToolArgumentsTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

    @Test
    void relativeAndIsoDatesAreParsed() {
        assertThat(ToolArguments.optionalDate("bugün", TODAY)).isEqualTo(TODAY);
        assertThat(ToolArguments.optionalDate("YARIN", TODAY)).isEqualTo(TODAY.plusDays(1));
        assertThat(ToolArguments.optionalDate("tomorrow", TODAY)).isEqualTo(TODAY.plusDays(1));
        assertThat(ToolArguments.optionalDate("2026-12-05", TODAY)).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(ToolArguments.optionalDate("  ", TODAY)).isNull();
        assertThat(ToolArguments.optionalDate(null, TODAY)).isNull();
    }

    @Test
    void invalidDateGivesTurkishHint() {
        assertThatThrownBy(() -> ToolArguments.optionalDate("05.12.2026", TODAY))
                .isInstanceOf(InvalidInputException.class)
                .hasMessageContaining("YYYY-AA-GG").hasMessageContaining("2026-12-03");
    }

    @Test
    void requiredDateRejectsBlank() {
        assertThat(ToolArguments.requiredDate("yarın", TODAY, "deliveryDate")).isEqualTo(TODAY.plusDays(1));
        assertThatThrownBy(() -> ToolArguments.requiredDate(" ", TODAY, "deliveryDate"))
                .isInstanceOf(InvalidInputException.class).hasMessage("'deliveryDate' boş olamaz.");
    }

    @Test
    void enumsAcceptCodeOrTurkishLabel() {
        assertThat(ToolArguments.optionalEnum("new", OrderStatus.class, "durum")).isEqualTo(OrderStatus.NEW);
        assertThat(ToolArguments.optionalEnum("Planlandı", OrderStatus.class, "durum")).isEqualTo(OrderStatus.PLANNED);
        assertThat(ToolArguments.optionalEnum("in transit", OrderStatus.class, "durum"))
                .isEqualTo(OrderStatus.IN_TRANSIT);
        assertThat(ToolArguments.optionalEnum("müsait", VehicleStatus.class, "araç durumu"))
                .isEqualTo(VehicleStatus.AVAILABLE);
        assertThat(ToolArguments.optionalEnum(null, OrderStatus.class, "durum")).isNull();
    }

    @Test
    void invalidEnumListsValidValues() {
        assertThatThrownBy(() -> ToolArguments.optionalEnum("bekliyor", OrderStatus.class, "durum"))
                .isInstanceOf(InvalidInputException.class)
                .hasMessageStartingWith("Geçersiz durum: 'bekliyor'")
                .hasMessageContaining("NEW (Yeni)").hasMessageContaining("CANCELLED (İptal edildi)");
    }

    @Test
    void orderNumbersAreNormalizedAndValidated() {
        assertThat(ToolArguments.orderNo(" sp-10423 ")).isEqualTo("SP-10423");
        assertThat(ToolArguments.orderNo("10423")).isEqualTo("SP-10423");
        assertThatThrownBy(() -> ToolArguments.orderNo("abc"))
                .isInstanceOf(InvalidInputException.class).hasMessageContaining("SP-10423 biçiminde");
        assertThatThrownBy(() -> ToolArguments.orderNo(""))
                .isInstanceOf(InvalidInputException.class).hasMessage("'orderNo' boş olamaz.");
    }

    @Test
    void limitIsClampedToMaxItems() {
        assertThat(ToolArguments.limit(null)).isEqualTo(20);
        assertThat(ToolArguments.limit(5)).isEqualTo(5);
        assertThat(ToolArguments.limit(500)).isEqualTo(20);
        assertThat(ToolArguments.limit(0)).isEqualTo(1);
    }
}
