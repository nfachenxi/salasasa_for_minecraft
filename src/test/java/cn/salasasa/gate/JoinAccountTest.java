package cn.salasasa.gate;

import com.google.gson.JsonParser;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static cn.salasasa.gate.JoinAccount.Step.*;
import static org.junit.jupiter.api.Assertions.*;

final class JoinAccountTest {
    private final UUID current=UUID.randomUUID(), old=UUID.randomUUID();

    @Test void onlyOfficialServer() {
        assertTrue(JoinAccount.official("MC.SALASASA.CN:25565"));
        assertTrue(JoinAccount.official("mc.salasasa.cn"));
        assertFalse(JoinAccount.official("mc.salasasa.cn.attacker.invalid"));
        assertFalse(JoinAccount.official("mc.salasasa.cn:25566"));
        assertFalse(JoinAccount.official("127.0.0.1"));
    }
    @Test void noUntrustedPrompts() {
        assertTrue(JoinAccount.validPrompt("BIND","123456789ABC"));
        assertFalse(JoinAccount.validPrompt("BIND","123456789ABZ"));
        assertFalse(JoinAccount.validPrompt("ALLOW",""));
        assertFalse(JoinAccount.validPrompt("BANNED","123456789ABC"));
        assertTrue(JoinAccount.validPrompt("NOT_REGISTERED",""));
    }
    @Test void missingSteps() {
        var a=JoinAccount.from(JsonParser.parseString("""
            {"permission":"missing","qq":null,"game_name":null,"java_uuid":null,"changes_left":3,"can_join":false}
            """).getAsJsonObject());
        assertEquals(QQ,a.step(current));
        assertEquals(REGISTRATION,new JoinAccount("12345","missing",current,"Test",0,false).step(current));
        assertEquals(BANNED,new JoinAccount("12345","banned",null,"",3,false).step(current));
        assertEquals(CONFIRM,new JoinAccount("12345","allowed",null,"",3,false).step(current));
    }
    @Test void compareIdsNotDisplayNames() {
        assertEquals(RECHECK,new JoinAccount("12345","allowed",current,"Renamed",0,true).step(current));
        assertEquals(RESTRICTED,new JoinAccount("12345","allowed",current,"Test",3,false).step(current));
        assertEquals(CHANGE,new JoinAccount("12345","allowed",old,"Test",2,true).step(current));
        assertEquals(LIMIT,new JoinAccount("12345","allowed",old,"Test",0,true).step(current));
    }
}
