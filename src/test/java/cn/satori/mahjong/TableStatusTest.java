package cn.satori.mahjong;

import cn.salasasa.platform.RuleCatalog;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TableStatusTest {
    @Test void allPresetsHaveLocalisedFamilyAndPhase() {
        for (var spec : RuleCatalog.all()) {
            String label = TableStatus.local(spec.preset(), true, true, spec.seatCount());
            assertTrue(label.startsWith("本地对局 · 休闲模式\n"));
            assertFalse(label.contains(spec.preset()));
            assertTrue(label.contains("对局中 · " + spec.seatCount() + "/" + spec.seatCount()));
            assertFalse(TableStatus.family(spec.roomRule(), spec.subRule(), spec.seatCount()).isEmpty());
        }
        assertEquals("本地对局 · 竞技模式\n南昌麻将 · 标准 · 等候中 · 3/4",
                TableStatus.local("nanchang_standard", false, false, 3));
    }

    @Test void untrustedSeatReportsAreCosmeticOnly() {
        var json = JsonParser.parseString("""
                {"phase":"playing","mode":"match","tier":"advanced","capacity":3,"occupied":3,
                 "room_rule":"riichi","bots":[3,2,0],"hands":["ask","pending","shown"]}
                """).getAsJsonObject();
        var status = TableStatus.parse(json, false);
        assertEquals("联机对局 · 高级场\n三人立直 · 对局中 · 3/3", status.label(""));
        assertEquals(0, status.hands());
        assertEquals(0, status.bots());
        var actual = TableStatus.parse(json, true);
        assertEquals(0x321, actual.hands());
        assertEquals(0x123, actual.bots());
        json.addProperty("room_rule", "injected\ncaption");
        json.addProperty("tier", "injected");
        json.addProperty("capacity", 99);
        assertEquals("联机对局 · 匹配场\n对局中", TableStatus.parse(json, false).label(""));
    }

    @Test void missingMetadataDoesNotInventOccupancyOrPhase() {
        assertEquals("联机对局 · 自定义\n立直麻将 · 天凤规",
                new TableStatus("", "custom", "", "", "", -1, 0, 0, 0).label("tenhou"));
        assertEquals("联机匹配\n匹配中",
                new TableStatus("queue", "match", "", "", "", -1, 0, 0, 0).label(""));
        assertEquals("联机大厅", TableStatus.LOBBY.label(""));
    }

    @Test void chairChangesDoNotOverwriteAdjacentSeats() {
        int old = TableStatus.ALL_LOCKED;
        for (int i = 0; i < 4; i++) {
            int updated = TableStatus.put(old, i, TableStatus.ASK);
            for (int seat = 0; seat < 4; seat++)
                assertEquals(i == seat ? TableStatus.ASK : TableStatus.LOCKED, TableStatus.get(updated, seat));
        }
    }
}
