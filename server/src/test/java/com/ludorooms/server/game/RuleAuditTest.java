package com.ludorooms.server.game;

import com.ludorooms.server.ClientHandler;
import com.ludorooms.server.Room;
import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.game.BoardGeometry;
import com.ludorooms.shared.game.PlayerColor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.geom.Point2D;
import java.net.Socket;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Rule audit: one test per Ludo rule that had no test of its own.
 * (Rules already covered live in RuleEngineTest, GameRoomTest and GameRankingTest.)
 */
public class RuleAuditTest {

    private final RuleEngine rules = new RuleEngine();
    private GameRoom game;

    @AfterEach
    public void tearDown() {
        if (game != null) {
            game.stop();
        }
    }

    @Test
    @DisplayName("Leaving the yard puts the token on its own start square (every color)")
    public void testLeavingYardLandsOnOwnStart() {
        for (PlayerColor color : PlayerColor.values()) {
            Player p = new Player("p", color);
            Pawn pawn = p.getPawns().get(0);
            rules.applyMove(p, pawn, 6, List.of(p));
            assertEquals(color.getStartOffset(), pawn.getAbsoluteTrackIndex(), color + " should land on its own start");
        }
    }

    @Test
    @DisplayName("Tokens move clockwise one cell per step along their own path into their own home column")
    public void testPathIsClockwiseIntoOwnHomeColumn() {
        // the 52 track cells go round the board clockwise (positive shoelace sum with y pointing down)
        double area = 0;
        for (int i = 0; i < BoardGeometry.TRACK_CELL_COUNT; i++) {
            Point2D.Float a = BoardGeometry.TRACK_COORDINATES[i];
            Point2D.Float b = BoardGeometry.TRACK_COORDINATES[(i + 1) % BoardGeometry.TRACK_CELL_COUNT];
            area += a.x * b.y - b.x * a.y;
        }
        assertTrue(area > 0, "track should run clockwise");

        for (PlayerColor color : PlayerColor.values()) {
            Point2D.Float start = BoardGeometry.getCoordinates(color, 0, 1);
            assertEquals(BoardGeometry.TRACK_COORDINATES[color.getStartOffset()], start, color + " starts on its start cell");
            // every step moves to a neighbouring cell (diagonal only at the four inner corners,
            // where the track turns around the centre square, as on a real board)
            for (int step = 1; step < BoardGeometry.STEPS_TO_FINISH - 1; step++) {
                Point2D.Float a = BoardGeometry.getCoordinates(color, 0, step);
                Point2D.Float b = BoardGeometry.getCoordinates(color, 0, step + 1);
                assertEquals(1.0, Math.max(Math.abs(a.x - b.x), Math.abs(a.y - b.y)), 0.001, color + " step " + step + " -> " + (step + 1));
            }
            // steps 52..57 are this color's own home column
            Point2D.Float[] home = BoardGeometry.HOME_COLUMNS.get(color);
            for (int i = 0; i < home.length; i++) {
                assertEquals(home[i], BoardGeometry.getCoordinates(color, 0, 52 + i), color + " home column cell " + i);
            }
        }
    }

    @Test
    @DisplayName("Finished tokens can't be selected")
    public void testFinishedTokenCannotMove() {
        Player red = new Player("alice", PlayerColor.RED);
        Pawn done = red.getPawns().get(0);
        done.setSteps(BoardGeometry.STEPS_TO_FINISH);
        for (int roll = 1; roll <= 6; roll++) {
            assertFalse(rules.isMoveLegal(red, done, roll));
            assertFalse(rules.getLegalMoves(red, roll, List.of(red)).contains(done));
        }
    }

    @Test
    @DisplayName("The safe squares are exactly the four start squares and the four stars; no capture on a star")
    public void testStartsAndStarsAreSafe() {
        Set<Integer> starts = Set.of(0, 13, 26, 39);
        Set<Integer> stars = Set.of(8, 21, 34, 47);
        for (PlayerColor c : PlayerColor.values()) {
            assertTrue(starts.contains(c.getStartOffset()));
        }
        assertEquals(8, BoardGeometry.SAFE_CELLS.size());
        assertTrue(BoardGeometry.SAFE_CELLS.containsAll(starts));
        assertTrue(BoardGeometry.SAFE_CELLS.containsAll(stars));

        Player red = new Player("alice", PlayerColor.RED);
        Player green = new Player("bob", PlayerColor.GREEN);
        Pawn greenPawn = green.getPawns().get(0);
        greenPawn.setSteps(48); // (13 + 48 - 1) % 52 = 8, the star
        assertEquals(8, greenPawn.getAbsoluteTrackIndex());
        Pawn redPawn = red.getPawns().get(0);
        redPawn.setSteps(6);    // track 5, three short of the star
        RuleEngine.MoveResult result = rules.applyMove(red, redPawn, 3, List.of(red, green));
        assertEquals(8, redPawn.getAbsoluteTrackIndex());
        assertTrue(result.getCapturedPawns().isEmpty());
        assertEquals(48, greenPawn.getSteps(), "the green token stays on the star");
    }

    @Test
    @DisplayName("Two opponent tokens on the same normal square are both captured")
    public void testTwoOpponentTokensBothCaptured() {
        Player red = new Player("alice", PlayerColor.RED);
        Player green = new Player("bob", PlayerColor.GREEN);
        Pawn g0 = green.getPawns().get(0);
        Pawn g1 = green.getPawns().get(1);
        g0.setSteps(45); // (13 + 45 - 1) % 52 = 5, a normal square
        g1.setSteps(45);
        assertFalse(BoardGeometry.isSafeCell(5));
        Pawn redPawn = red.getPawns().get(0);
        redPawn.setSteps(4); // track 3

        RuleEngine.MoveResult result = rules.applyMove(red, redPawn, 2, List.of(red, green));
        assertEquals(2, result.getCapturedPawns().size());
        assertTrue(g0.isInYard());
        assertTrue(g1.isInYard());
        assertTrue(result.isExtraTurn());
    }

    // --- no sharing with your own tokens except on safe squares ---

    @Test
    @DisplayName("A token can't move onto its own token on a normal square")
    public void testOwnTokenBlocksNormalSquare() {
        Player red = new Player("alice", PlayerColor.RED);
        Pawn a = red.getPawns().get(0);
        Pawn b = red.getPawns().get(1);
        a.setSteps(6); // track 5, normal
        b.setSteps(4);
        assertFalse(BoardGeometry.isSafeCell(a.getAbsoluteTrackIndex()));
        assertFalse(rules.isMoveLegal(red, b, 2));
        assertFalse(rules.getLegalMoves(red, 2, List.of(red)).contains(b));
        assertThrows(IllegalArgumentException.class, () -> rules.applyMove(red, b, 2, List.of(red)));
        assertTrue(rules.isMoveLegal(red, b, 3), "landing past it is fine");
    }

    @Test
    @DisplayName("Own tokens can share a star square")
    public void testOwnTokensShareStar() {
        Player red = new Player("alice", PlayerColor.RED);
        Pawn a = red.getPawns().get(0);
        Pawn b = red.getPawns().get(1);
        a.setSteps(9); // track 8, star
        b.setSteps(6);
        assertTrue(BoardGeometry.isSafeCell(a.getAbsoluteTrackIndex()));
        rules.applyMove(red, b, 3, List.of(red));
        assertEquals(9, b.getSteps());
        assertEquals(9, a.getSteps());
    }

    @Test
    @DisplayName("Own tokens can share the start square, including when leaving the yard")
    public void testOwnTokensShareStart() {
        Player red = new Player("alice", PlayerColor.RED);
        Pawn a = red.getPawns().get(0);
        Pawn b = red.getPawns().get(1);
        a.setSteps(1); // on red's start
        assertTrue(rules.isMoveLegal(red, b, 6), "a second token can leave the yard onto the start");
        rules.applyMove(red, b, 6, List.of(red));
        assertEquals(1, b.getSteps());

        // another color's start counts too: green's start is red's step 14 (track 13)
        Pawn c = red.getPawns().get(2);
        Pawn d = red.getPawns().get(3);
        c.setSteps(14);
        d.setSteps(10);
        assertTrue(BoardGeometry.isSafeCell(c.getAbsoluteTrackIndex()));
        assertTrue(rules.isMoveLegal(red, d, 4));
    }

    @Test
    @DisplayName("A token can't move onto its own token in the home column")
    public void testOwnTokenBlocksHomeColumn() {
        Player red = new Player("alice", PlayerColor.RED);
        Pawn a = red.getPawns().get(0);
        Pawn b = red.getPawns().get(1);
        a.setSteps(54);
        b.setSteps(50);
        assertFalse(rules.isMoveLegal(red, b, 4));
        assertTrue(rules.isMoveLegal(red, b, 5));
    }

    @Test
    @DisplayName("The final home holds all 4 tokens")
    public void testFinalHomeHoldsFour() {
        Player red = new Player("alice", PlayerColor.RED);
        for (int i = 0; i < 3; i++) {
            red.getPawns().get(i).setSteps(BoardGeometry.STEPS_TO_FINISH);
        }
        Pawn last = red.getPawns().get(3);
        last.setSteps(55);
        assertTrue(rules.isMoveLegal(red, last, 3));
        RuleEngine.MoveResult result = rules.applyMove(red, last, 3, List.of(red));
        assertTrue(result.isGameWon());
    }

    @Test
    @DisplayName("Landing on an opponent on a normal square still captures; any tokens can share a safe square")
    public void testOpponentsStillCapturedAndShareSafe() {
        Player red = new Player("alice", PlayerColor.RED);
        Player green = new Player("bob", PlayerColor.GREEN);
        Pawn g = green.getPawns().get(0);
        g.setSteps(45); // track 5, normal
        Pawn r = red.getPawns().get(0);
        r.setSteps(4);
        assertTrue(rules.isMoveLegal(red, r, 2), "an opponent never blocks");
        assertEquals(1, rules.applyMove(red, r, 2, List.of(red, green)).getCapturedPawns().size());

        g.setSteps(48); // track 8, star
        r.setSteps(6);
        assertTrue(rules.isMoveLegal(red, r, 3));
        assertTrue(rules.applyMove(red, r, 3, List.of(red, green)).getCapturedPawns().isEmpty());
    }

    // --- server checks: only the current player may roll and move ---

    private ClientHandler handler(String name, List<String> sink) {
        return new ClientHandler(new Socket(), null, null, null) {
            @Override
            public String getNickname() {
                return name;
            }

            @Override
            public synchronized void sendMessage(String msg) {
                sink.add(msg);
            }
        };
    }

    @Test
    @DisplayName("Only the current player can roll and move; the server rejects everything else")
    public void testServerRejectsOutOfTurnActions() {
        List<String> toAlice = new CopyOnWriteArrayList<>();
        List<String> toBob = new CopyOnWriteArrayList<>();
        ClientHandler alice = handler("alice", toAlice);
        ClientHandler bob = handler("bob", toBob);
        Room room = new Room("RULE01", 4, alice);
        room.addMember(alice);
        room.addMember(bob);
        game = new GameRoom(room);
        room.setActiveGame(game);
        game.startMatch(); // alice (red) to play

        toBob.clear();
        game.handleRoll(bob);
        assertTrue(toBob.contains(Protocol.CMD_ERR + "|Not your turn to roll."));
        game.handleMove(bob, "YELLOW-0");
        assertTrue(toBob.contains(Protocol.CMD_ERR + "|Not your turn to move."));

        toAlice.clear();
        game.handleMove(alice, "RED-0");
        assertTrue(toAlice.contains(Protocol.CMD_ERR + "|Roll the dice first."));

        game.getDice().setFixedRoll(6);
        game.handleRoll(alice);
        game.handleRoll(alice);
        assertTrue(toAlice.contains(Protocol.CMD_ERR + "|You already rolled."));

        game.handleMove(alice, "YELLOW-0"); // not one of her legal pawns
        assertTrue(toAlice.contains(Protocol.CMD_ERR + "|Can't move YELLOW-0"));
        assertEquals("alice", game.getCurrentPlayer().getNickname(), "rejected actions don't change the turn");
    }

    @Test
    @DisplayName("A move blocked by your own token is rejected by the server, and with no other move the turn passes")
    public void testBlockedMoveRejectedAndAutoPass() {
        List<String> toAlice = new CopyOnWriteArrayList<>();
        ClientHandler alice = handler("alice", toAlice);
        ClientHandler bob = handler("bob", new CopyOnWriteArrayList<>());
        Room room = new Room("RULE02", 4, alice);
        room.addMember(alice);
        room.addMember(bob);
        game = new GameRoom(room);
        room.setActiveGame(game);
        game.startMatch(); // alice (red) to play

        // two red tokens out, 2 apart on normal squares; the other two in the yard
        Player red = game.getCurrentPlayer();
        red.getPawns().get(0).setSteps(6);
        red.getPawns().get(1).setSteps(4);

        // roll 2: RED-1 is blocked, RED-0 can still move -> the server refuses RED-1
        game.getDice().setFixedRoll(2);
        game.handleRoll(alice);
        assertTrue(toAlice.stream().anyMatch(m -> m.startsWith(Protocol.CMD_VALID_MOVES) && m.contains("RED-0") && !m.contains("RED-1")));
        game.handleMove(alice, "RED-1");
        assertTrue(toAlice.contains(Protocol.CMD_ERR + "|Can't move RED-1"));
        assertEquals(4, red.getPawns().get(1).getSteps());
        game.handleMove(alice, "RED-0"); // to 8; bob's turn
        assertEquals("bob", game.getCurrentPlayer().getNickname());

        // bob has nothing out: auto-pass back to alice
        game.getDice().setFixedRoll(3);
        game.handleRoll(bob);
        assertEquals("alice", game.getCurrentPlayer().getNickname());

        // 53 -> 55 and 55 -> 57 are blocked by her own tokens in the home column,
        // 57 + 2 overshoots, and the yard needs a 6: no legal move, so the turn passes
        red.getPawns().get(0).setSteps(53);
        red.getPawns().get(1).setSteps(55);
        red.getPawns().get(2).setSteps(57);
        red.getPawns().get(3).setSteps(0);
        toAlice.clear();
        game.getDice().setFixedRoll(2);
        game.handleRoll(alice);
        assertTrue(toAlice.contains(Protocol.CMD_VALID_MOVES + "|"));
        assertEquals("bob", game.getCurrentPlayer().getNickname());
    }
}
