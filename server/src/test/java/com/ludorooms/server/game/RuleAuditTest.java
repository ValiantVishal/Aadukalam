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

    @Test
    @DisplayName("A player's own tokens can share a square")
    public void testOwnTokensShareSquare() {
        Player red = new Player("alice", PlayerColor.RED);
        Pawn a = red.getPawns().get(0);
        Pawn b = red.getPawns().get(1);
        a.setSteps(6);
        b.setSteps(4);
        RuleEngine.MoveResult result = rules.applyMove(red, b, 2, List.of(red));
        assertTrue(result.getCapturedPawns().isEmpty());
        assertEquals(6, a.getSteps());
        assertEquals(6, b.getSteps());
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
}
