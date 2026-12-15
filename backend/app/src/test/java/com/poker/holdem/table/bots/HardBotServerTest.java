package com.poker.holdem.table.bots;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The training side (training/holdem/hard_bots.py) sends these lines; tests there play whole hands. */
class HardBotServerTest {

    private static final String FLOP = """
            {"id":17,"style":50,"view":{"hand":1,"button":0,"street":"FLOP","board":["Ah","Kd","2c"],
            "pot":60,"currentBet":0,"seats":[
            {"seat":0,"stack":970,"streetBet":0,"status":"ACTIVE","hole":["As","Ad"]},
            {"seat":1,"stack":970,"streetBet":0,"status":"ACTIVE","hole":[]}]},
            "legal":{"seat":0,"canCheck":true,"callAmount":0,"canRaise":true,"minRaiseTo":10,"maxRaiseTo":970}}
            """.replace("\n", "");

    private static final String FACING_ALL_IN = """
            {"id":18,"style":20,"view":{"hand":1,"button":1,"street":"PRE_FLOP","board":[],
            "pot":1010,"currentBet":1000,"seats":[
            {"seat":0,"stack":990,"streetBet":10,"status":"ACTIVE","hole":["7c","2d"]},
            {"seat":1,"stack":0,"streetBet":1000,"status":"ALL_IN","hole":[]},
            {"seat":2,"stack":500,"streetBet":0,"status":"FOLDED","hole":[]},
            {"seat":3,"stack":800,"streetBet":0,"status":null,"hole":[]}]},
            "legal":{"seat":0,"canCheck":false,"callAmount":990,"canRaise":false,"minRaiseTo":0,"maxRaiseTo":1000}}
            """.replace("\n", "");

    @Test
    void betsTopSetOrTrapsIt() {
        HardBotServer server = new HardBotServer(1);
        String move = server.handle(FLOP);
        assertThat(move).matches("\\{\"action\":\"(RAISE|CHECK)\",\"amount\":\\d+}");
    }

    @Test
    void foldsSevenDeuceToAnAllIn() {
        HardBotServer server = new HardBotServer(1);
        assertThat(server.handle(FACING_ALL_IN)).isEqualTo("{\"action\":\"FOLD\",\"amount\":0}");
    }
}
