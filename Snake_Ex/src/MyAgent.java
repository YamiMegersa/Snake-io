import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

// This is the main class required by the competition
import za.ac.wits.snake.DevelopmentAgent;

public class MyAgent extends DevelopmentAgent {

    private int boardWidth;
    private int boardHeight;
    private String currentDir; // "up", "down", "left", "right"
    private int movesWithoutEating = 0; // NEW: Tracks "hunger"

    public static void main(String args[]) {
        MyAgent agent = new MyAgent();
        MyAgent.start(agent, args);
    }

    @Override
    public void run() {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(System.in))) {
            // Read initialisation string
            String initString = br.readLine();
            String[] temp = initString.split(" ");
            int nSnakes = Integer.parseInt(temp[0]);
            this.boardWidth = Integer.parseInt(temp[1]);
            this.boardHeight = Integer.parseInt(temp[2]);
            this.currentDir = "right"; // Initial assumption

            while (true) {
                String line = br.readLine();
                if (line.contains("Game Over")) {
                    break;
                }

                // 1. --- PARSE GAME STATE ---
                String appleLine = line;
                Point apple = new Point(appleLine.split(" ")[0], appleLine.split(" ")[1]);

                int mySnakeNum = Integer.parseInt(br.readLine());

                List<Snake> snakes = new ArrayList<>();
                for (int i = 0; i < nSnakes; i++) {
                    String snakeLine = br.readLine();
                    snakes.add(new Snake(snakeLine));
                }

                Snake mySnake = snakes.get(mySnakeNum);

                if (!mySnake.isAlive()) {
                    System.out.println("0"); 
                    this.movesWithoutEating = 0; // Reset on death
                    continue;
                }
                
                this.currentDir = mySnake.getDirection();

                Set<Point> obstacles = new HashSet<>();
                for (Snake s : snakes) {
                    if (s.isAlive()) {
                        obstacles.addAll(s.getBody());
                    }
                }

                // 2. --- RUN AI LOGIC (Translated from snake.py) ---
                Pathfinder ai = new Pathfinder(boardWidth, boardHeight, obstacles);
                List<Point> chosenPath = null;

                // LOGIC 1: Try to find a SAFE path to the apple
                List<Point> path_1 = ai.bfs(mySnake.getHead(), apple);

                if (!path_1.isEmpty()) {
                    // Path to apple exists. Is it safe?
                    // Simulate eating: tail moves, old head becomes body
                    Set<Point> futureObstacles = new HashSet<>(obstacles);
                    futureObstacles.remove(mySnake.getTail()); // Old tail spot is now free
                    futureObstacles.add(mySnake.getHead()); // Old head spot is now body
                    
                    Pathfinder futureAi = new Pathfinder(boardWidth, boardHeight, futureObstacles);
                    
                    // Check path from NEW head (apple) to NEW tail (old tail's pos)
                    List<Point> path_2 = futureAi.bfs(apple, mySnake.getTail());

                    if (!path_2.isEmpty()) {
                        // It's safe! Go for the apple.
                        chosenPath = path_1;
                        this.movesWithoutEating = 0; // Reset counter
                    }
                }

                // LOGIC 2: If apple path fails, try a "SMART STALL"
                if (chosenPath == null) {
                    this.movesWithoutEating++; // Increment stall counter
                    
                    Point stallMove = null;
                    // Use a heuristic for "max moves" (e.g., board width)
                    int maxStallMoves = this.boardWidth * 2; 

                    // This logic mimics the Python script:
                    // If not stalling for too long, explore (longest_path)
                    // If stalling for a while, jitter (any_safe_move)
                    if (this.movesWithoutEating < maxStallMoves / 2) {
                        stallMove = ai.findStallMove(mySnake.getHead(), mySnake.getTail(), true); // Find LONGEST
                    } else {
                        stallMove = ai.findStallMove(mySnake.getHead(), mySnake.getTail(), false); // Find ANY
                    }
                    
                    if (stallMove != null) {
                        chosenPath = new ArrayList<>();
                        chosenPath.add(stallMove);
                    }
                }

                // LOGIC 3: If apple AND smart stall fail, fall back to "chasing the tail"
                if (chosenPath == null || chosenPath.isEmpty()) {
                    obstacles.remove(mySnake.getTail());
                    ai.setObstacles(obstacles); // Update AI
                    chosenPath = ai.bfs(mySnake.getHead(), mySnake.getTail());
                }
                
                // 3. --- CONVERT PATH TO MOVE AND SEND ---
                if (chosenPath != null && !chosenPath.isEmpty()) {
                    Point nextStep = chosenPath.get(0);
                    int move = convertPointToMove(mySnake.getHead(), nextStep);
                    System.out.println(move);
                } else {
                    // ALL LOGIC FAILED: We are trapped. Go straight.
                    System.out.println("5"); // 5 = Straight
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private int convertPointToMove(Point head, Point nextStep) {
        if (nextStep.x < head.x) return 2; // Left
        if (nextStep.x > head.x) return 3; // Right
        if (nextStep.y < head.y) return 0; // Up
        if (nextStep.y > head.y) return 1; // Down
        return 5; // Straight
    }


    // =================================================================
    // == HELPER CLASSES (Nested Static Classes)
    // =================================================================

    /**
     * A simple class to represent an (x, y) coordinate.
     */
    static class Point {
        final int x;
        final int y;

        public Point(int x, int y) {
            this.x = x;
            this.y = y;
        }
        
        public Point(String xStr, String yStr) {
            this.x = Integer.parseInt(xStr);
            this.y = Integer.parseInt(yStr);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            Point point = (Point) o;
            return x == point.x && y == point.y;
        }

        @Override
        public int hashCode() {
            return 31 * x + y;
        }
        
        @Override
        public String toString() {
            return "(" + x + "," + y + ")";
        }
    }

    // -----------------------------------------------------------------

    /**
     * Parses a snake's state string and reconstructs its body.
     */
    static class Snake {
        private boolean alive;
        private int length;
        private int kills;
        private List<Point> body = new ArrayList<>();
        private Point head;
        private Point tail;

        public Snake(String line) {
            String[] parts = line.split(" ");
            this.alive = parts[0].equals("alive");
            if (!this.alive) return;

            this.length = Integer.parseInt(parts[1]);
            this.kills = Integer.parseInt(parts[2]);

            List<Point> kinks = new ArrayList<>();
            for (int i = 3; i < parts.length; i++) {
                String[] coords = parts[i].split(",");
                kinks.add(new Point(coords[0], coords[1]));
            }

            this.head = kinks.get(0);
            this.body.add(this.head);

            for (int i = 0; i < kinks.size() - 1; i++) {
                Point start = kinks.get(i);
                Point end = kinks.get(i + 1);

                int dx = Integer.signum(end.x - start.x); 
                int dy = Integer.signum(end.y - start.y); 

                Point current = start;
                while (!current.equals(end)) {
                    current = new Point(current.x + dx, current.y + dy);
                    this.body.add(current);
                }
            }
            this.tail = this.body.get(this.body.size() - 1);
        }
        
        public boolean isAlive() { return alive; }
        public Point getHead() { return head; }
        public Point getTail() { return tail; }
        public List<Point> getBody() { return body; }
        
        public String getDirection() {
            if (body.size() < 2) return "right"; 
            Point p1 = body.get(0); // Head
            Point p2 = body.get(1); // Neck
            
            if (p1.x < p2.x) return "left";
            if (p1.x > p2.x) return "right";
            if (p1.y < p2.y) return "up";
            if (p1.y > p2.y) return "down";
            
            return "right";
        }
    }

    // -----------------------------------------------------------------

    /**
     * Translates the BFS and pathfinding logic from snake.py.
     */
    static class Pathfinder {
        private int width;
        private int height;
        private Set<Point> obstacles;

        public Pathfinder(int width, int height, Set<Point> obstacles) {
            this.width = width;
            this.height = height;
            this.obstacles = obstacles;
        }

        public void setObstacles(Set<Point> obstacles) {
            this.obstacles = obstacles;
        }
        
        /** Helper for distance calculation */
        private int distance(Point p1, Point p2) {
            return Math.abs(p1.x - p2.x) + Math.abs(p1.y - p2.y);
        }

        private boolean isPositionFree(Point p) {
            if (p.x < 0 || p.x >= width || p.y < 0 || p.y >= height) {
                return false;
            }
            if (obstacles.contains(p)) {
                return false;
            }
            return true;
        }

        private List<Point> getValidNeighbors(Point p) {
            List<Point> neighbors = new ArrayList<>();
            int[] dx = {0, 0, 1, -1};
            int[] dy = {1, -1, 0, 0}; // Down, Up, Right, Left

            for (int i = 0; i < 4; i++) {
                Point next = new Point(p.x + dx[i], p.y + dy[i]);
                if (isPositionFree(next)) {
                    neighbors.add(next);
                }
            }
            return neighbors;
        }
        
        
        // *** THIS IS THE UPGRADED STALL FUNCTION ***
        /**
         * Finds a safe "stall" move.
         * @param findLongest If true, finds the safe neighbor FARTHEST from the tail.
         * If false, finds the FIRST safe neighbor.
         */
        public Point findStallMove(Point start, Point tail, boolean findLongest) {
            List<Point> neighbors = getValidNeighbors(start);
            Collections.shuffle(neighbors); // Avoid directional bias

            Point bestMove = null;
            int maxDist = -1;

            for (Point neighbor : neighbors) {
                // Simulate making this move.
                Set<Point> futureObstacles = new HashSet<>(this.obstacles);
                futureObstacles.add(start); // Old head is now body
                futureObstacles.remove(tail); // Tail will move, so its spot is safe
                
                Pathfinder futureAi = new Pathfinder(this.width, this.height, futureObstacles);
                
                // Check: From this new 'neighbor' spot, can we still reach our tail?
                List<Point> path = futureAi.bfs(neighbor, tail);
                
                if (!path.isEmpty()) {
                    // YES! This move is safe.
                    if (!findLongest) {
                        return neighbor; // Found 'any' safe move.
                    }

                    // We want the longest path, so check distance
                    int dist = distance(neighbor, tail);
                    if (dist > maxDist) {
                        maxDist = dist;
                        bestMove = neighbor;
                    }
                }
            }
            
            return bestMove; // Returns the longest safe move, or null if all are traps
        }

        /**
         * Breadth-First Search (BFS) algorithm.
         */
        public List<Point> bfs(Point start, Point end) {
            Queue<Point> q = new LinkedList<>();
            q.add(start);

            Set<Point> visited = new HashSet<>();
            visited.add(start);

            Map<Point, Point> prev = new HashMap<>();
            prev.put(start, null);

            while (!q.isEmpty()) {
                Point node = q.poll();

                if (node.equals(end)) {
                    return reconstructPath(prev, end);
                }

                for (Point next_node : getValidNeighbors(node)) {
                    if (!visited.contains(next_node)) {
                        q.add(next_node);
                        visited.add(next_node);
                        prev.put(next_node, node);
                    }
                }
            }

            return Collections.emptyList(); // No path found
        }

        private List<Point> reconstructPath(Map<Point, Point> prev, Point end) {
            List<Point> path = new ArrayList<>();
            Point p_node = end;
            
            while (prev.get(p_node) != null) {
                path.add(0, p_node); 
                p_node = prev.get(p_node);
            }

            return path;
        }
    }
}