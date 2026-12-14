package cn.satori.mahjong;

import com.google.gson.JsonParser;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PublicBoardTest {
    @Test void rotationsKeepEveryoneSeated() {
        for (int n : List.of(3, 4)) for (int i = 0; i < n; i++) for (int seat = 0; seat < 4; seat++) {
            var chairs = PublicBoard.layout(n, Map.of(i, seat));
            assertEquals(seat, chairs.get(i));
            assertEquals(n, new HashSet<>(chairs).size());
            if (n == 3) assertFalse(chairs.contains((seat + 2) % 4));
        }
        assertThrows(IllegalArgumentException.class, () -> PublicBoard.layout(4, Map.of(1, 2, 2, 2)));
    }

    @Test void twoRidersAndTwoGuestsMaskIndependently() {
        var packet = JsonParser.parseString("""
            {gamestate_id:g,room_rule:guobiao,display_id:t,hands:[ask,shown,none,shown],bots:[-1,-1,-1,-1],
             players_info:[
                {player_index:0,slot:0,username:a,hand_count:1,hand_tiles:[22],discard_tiles:[13]},
                {player_index:1,slot:1,username:b,hand_count:2,hand_tiles:[11,12],discard_tiles:[]},
                {player_index:2,username:c,hand_count:1,hand_tiles:[33],discard_tiles:[]},
                {player_index:3,username:d,hand_count:2,hand_tiles:[14],discard_tiles:[]}
             ]}
            """).getAsJsonObject();
        var board = new PublicBoard(packet, Map.of(0, 1, 1, 2), Set.of(1, 2));
        assertEquals(2, board.roster.getAsJsonArray("ghosts").size());
        assertEquals(TableStatus.ASK, TableStatus.get(board.actions, 1));
        assertEquals(TableStatus.SHOWN, TableStatus.get(board.actions, 2));
        assertFalse(board.frame.has("display_id"));
        var rows = board.frame.getAsJsonArray("players_info");
        for (int i = 0; i < 4; i++) {
            var row = rows.get(i).getAsJsonObject();
            assertFalse(row.has("slot"));
            assertEquals(List.of("[0]", "[11,12]", "[0]", "[0,0]").get(i), row.get("hand_tiles").toString());
        }
        assertEquals("[13]", rows.get(0).getAsJsonObject().get("discard_tiles").toString());
    }
}
