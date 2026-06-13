import java.io.*;
import java.util.*;
import za.ac.wits.snake.DevelopmentAgent;

public class MyAgent2 extends DevelopmentAgent {
    
    private static class Point {
        int x, y;
        Point(int x, int y) { this.x = x; this.y = y; }
        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            Point other = (Point) o;
            return x == other.x && y == other.y;
        }

        @Override
        public int hashCode() {
            return 31 * x + y;
        }
        int manhattan(Point other) { return Math.abs(x - other.x) + Math.abs(y - other.y); }
        @Override public String toString() { return "(" + x + "," + y + ")"; }
    }
    
    private static class Snake {
        boolean alive;
        int length;
        int kills;
        List<Point> body;
        Point head() { return body.get(0); }
        Point neck() { return body.get(1); }
        Point tail() { return body.get(body.size()-1); }
    }
    
    // ======= ENHANCED STATE TRACKING =======
    private int width, height, mySnakeNum;
    private Point apple;
    private Snake[] snakes;
    private Set<Point> obstacles;
    private int appleAge;
    private Map<Point, Integer> heatMap = new HashMap<>(); // danger heat map
    private List<Point> moveHistory = new ArrayList<>();
    
    // ======= MEDIUM-LEVEL CONFIGURATION =======
    private static final int LOOKAHEAD_DEPTH = 3;
    private static final int MIN_SAFE_SPACE = 8;
    private static final boolean AGGRESSIVE_MODE = true;
    // Toggle debug logging (goes to stderr so it doesn't interfere with moves on stdout)
    private static final boolean DEBUG = false;

    public static void main(String args[]) {
        MyAgent agent = new MyAgent();
        MyAgent.start(agent, args);
    }

    @Override
    public void run() {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(System.in))) {
            String initString = br.readLine();
            String[] temp = initString.split(" ");
            int nSnakes = Integer.parseInt(temp[0]);
            width = Integer.parseInt(temp[1]);
            height = Integer.parseInt(temp[2]);
            
            snakes = new Snake[nSnakes];

            while (true) {
                String line = br.readLine();
                if (line.contains("Game Over")) break;

                // Parse apple
                String[] appleCoords = line.split(" ");
                Point newApple = new Point(Integer.parseInt(appleCoords[0]), Integer.parseInt(appleCoords[1]));
                
                if (apple == null || !apple.equals(newApple)) {
                    apple = newApple;
                    appleAge = 0;
                } else {
                    appleAge++;
                }
                
                this.mySnakeNum = Integer.parseInt(br.readLine());
                
                // Build obstacles with enhanced prediction
                obstacles = new HashSet<>();
                for (int i = 0; i < nSnakes; i++) {
                    String snakeLine = br.readLine();
                    snakes[i] = parseSnake(snakeLine);
                    if (snakes[i].alive) {
                        for (Point p : snakes[i].body) {
                            obstacles.add(p);
                        }
                    }
                }
                
                // Enhanced obstacle management
                if (snakes[mySnakeNum].alive) {
                    obstacles.remove(snakes[mySnakeNum].head());
                    obstacles.remove(snakes[mySnakeNum].tail());
                    
                    // Remove tails of other snakes (they move)
                    for (int i = 0; i < snakes.length; i++) {
                        if (i != mySnakeNum && snakes[i].alive) {
                            obstacles.remove(snakes[i].tail());
                        }
                    }
                }

                // Update heat map for danger prediction
                updateHeatMap();
                
                int move = decideMove();
                System.out.println(move);
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
    
    private void updateHeatMap() {
        // Clear and rebuild heat map
        heatMap.clear();
        
        for (int i = 0; i < snakes.length; i++) {
            if (i == mySnakeNum || !snakes[i].alive) continue;
            
            Snake enemy = snakes[i];
            Point head = enemy.head();
            
            // Mark areas around enemy heads as dangerous
            for (int dx = -2; dx <= 2; dx++) {
                for (int dy = -2; dy <= 2; dy++) {
                    Point p = new Point(head.x + dx, head.y + dy);
                    if (isInBounds(p)) {
                        int danger = 10 - (Math.abs(dx) + Math.abs(dy)) * 2;
                        if (enemy.length >= snakes[mySnakeNum].length) {
                            danger *= 2; // More dangerous if enemy is larger
                        }
                        heatMap.put(p, heatMap.getOrDefault(p, 0) + danger);
                    }
                }
            }
        }
    }
    
    private Snake parseSnake(String snakeLine) {
        Snake snake = new Snake();
        String[] parts = snakeLine.split(" ");
        
        snake.alive = parts[0].equals("alive");
        snake.length = Integer.parseInt(parts[1]);
        snake.kills = Integer.parseInt(parts[2]);
        snake.body = new ArrayList<>();
        
        for (int i = 3; i < parts.length; i++) {
            String[] coords = parts[i].split(",");
            snake.body.add(new Point(Integer.parseInt(coords[0]), Integer.parseInt(coords[1])));
        }
        return snake;
    }
    
    private int decideMove() {
        Snake mySnake = snakes[mySnakeNum];
        if (!mySnake.alive) return 5;

        debug("decideMove: head=" + mySnake.head() + ", len=" + mySnake.length + ", apple=" + apple);

        // ======= ENHANCED SPAWN HANDLING =======
        if (mySnake.body.size() == 1) {
            return handleSpawnMove(mySnake);
        }

        // ======= STRATEGIC DECISION MAKING =======
        int appleValue = calculateAppleValue();
        boolean shouldChaseApple = shouldChaseApple(appleValue, mySnake);
        
        Integer appleMove = null;
        if (shouldChaseApple) {
            appleMove = findOptimalPathToApple(mySnake);
        }

        List<Integer> possibleMoves = getPossibleMoves(mySnake);
        List<Integer> safeMoves = filterSafeMoves(possibleMoves, mySnake);
        List<Integer> movesToUse = safeMoves.isEmpty() ? possibleMoves : safeMoves;

    debug("moves: possible=" + possibleMoves + " safe=" + safeMoves + " use=" + movesToUse + " appleMove=" + appleMove);

        // ======= LOOKAHEAD SAFETY CHECK =======
        List<Integer> futureSafeMoves = filterFutureSafeMoves(movesToUse, mySnake);
        if (!futureSafeMoves.isEmpty()) {
            movesToUse = futureSafeMoves;
        }

        // Apple chase with safety guarantee
        if (appleMove != null && movesToUse.contains(appleMove)) {
            if (isPathSafe(appleMove, mySnake)) {
                return convertToRelative(appleMove, mySnake);
            }
        }

        // ======= AGGRESSIVE TACTICS AGAINST WEAKER SNAKES =======
        if (AGGRESSIVE_MODE && mySnake.length > 5) {
            Integer killMove = findKillMove(mySnake, movesToUse);
            if (killMove != null) {
                return convertToRelative(killMove, mySnake);
            }
        }

        // ======= OPTIMIZED SURVIVAL MOVEMENT =======
        return getOptimizedSurvivalMove(mySnake, movesToUse);
    }
    
    private int handleSpawnMove(Snake mySnake) {
        List<Integer> possibleMoves = getPossibleMoves(mySnake);
        if (possibleMoves.isEmpty()) return 5;
        
        // For spawn, prioritize moves that give maximum space and center position
        int bestMove = possibleMoves.get(0);
        double bestScore = -Double.MAX_VALUE;
        Point center = new Point(width / 2, height / 2);
        
        for (int move : possibleMoves) {
            Point newPos = getNewPosition(mySnake.head(), move);
            double score = evaluateSpawnPosition(newPos, mySnake);
            
            // Strong center bias for spawn
            score -= newPos.manhattan(center) * 2;
            
            if (score > bestScore) {
                bestScore = score;
                bestMove = move;
            }
        }
        
        // Convert absolute to relative (assuming initial direction is right)
        return convertAbsoluteForSpawn(bestMove);
    }
    
    private double evaluateSpawnPosition(Point pos, Snake mySnake) {
        if (!isInBounds(pos)) return -1000;
        
        double score = 0;
        
        // Space evaluation with flood fill
        int space = calculateReachableSpace(pos, obstacles, 10);
        score += space * 2;
        
        // Distance from walls bonus
        int wallDistance = Math.min(pos.x, Math.min(pos.y, Math.min(width - pos.x - 1, height - pos.y - 1)));
        score += wallDistance * 3;
        
        // Danger avoidance
        score -= heatMap.getOrDefault(pos, 0);
        
        return score;
    }
    
    private int convertAbsoluteForSpawn(int absoluteMove) {
        // Assuming initial spawn direction is right
        switch (absoluteMove) {
            case 0: return 4; // up = left
            case 1: return 6; // down = right
            case 2: return 5; // left = straight (reverse - should avoid but handle)
            case 3: return 5; // right = straight
            default: return 5;
        }
    }
    
    private int calculateAppleValue() {
        return (int) Math.ceil(5 - appleAge * 0.1);
    }
    
    private boolean shouldChaseApple(int appleValue, Snake mySnake) {
        if (appleValue <= -4) return false;
        
        // Don't chase if contested by larger snakes
        for (Snake snake : snakes) {
            if (snake != mySnake && snake.alive && snake.length > mySnake.length) {
                if (snake.head().manhattan(apple) <= mySnake.head().manhattan(apple)) {
                    return false;
                }
            }
        }
        
        // Chase if we're small or apple is high value
        return mySnake.length < 15 || appleValue >= 2;
    }
    
    private Integer findOptimalPathToApple(Snake mySnake) {
        // Use BFS for simple shortest-path to apple
        List<Point> path = bfsPath(mySnake.head(), apple);
        if (path == null || path.size() < 2) return null;

        debug("findOptimalPathToApple: path=" + path);

        Point nextStep = path.get(1);
        return getMoveFromTo(mySnake.head(), nextStep);
    }

    // Simple BFS to find shortest path to goal (avoiding obstacles)
    private List<Point> bfsPath(Point start, Point goal) {
        if (start.equals(goal)) return Collections.singletonList(start);

        Queue<Point> queue = new LinkedList<>();
        Map<Point, Point> parent = new HashMap<>();
        Set<Point> visited = new HashSet<>();

        queue.add(start);
        visited.add(start);

        while (!queue.isEmpty()) {
            Point current = queue.poll();

            if (current.equals(goal)) {
                // reconstruct path
                List<Point> path = new ArrayList<>();
                Point p = goal;
                while (p != null) {
                    path.add(p);
                    p = parent.get(p);
                }
                Collections.reverse(path);
                return path;
            }

            for (int move = 0; move < 4; move++) {
                Point neighbor = getNewPosition(current, move);

                if (!isInBounds(neighbor) || obstacles.contains(neighbor) || visited.contains(neighbor)) {
                    continue;
                }

                visited.add(neighbor);
                parent.put(neighbor, current);
                queue.add(neighbor);
            }
        }

        return null; // no path found
    }


    
    private List<Integer> filterFutureSafeMoves(List<Integer> moves, Snake mySnake) {
        List<Integer> futureSafe = new ArrayList<>();
        
        for (int move : moves) {
            if (isMoveFutureSafe(move, mySnake)) {
                futureSafe.add(move);
            }
        }
        
        return futureSafe;
    }
    
    private boolean isMoveFutureSafe(int move, Snake mySnake) {
        // Simulate future state
        Point newHead = getNewPosition(mySnake.head(), move);
        Set<Point> futureObstacles = simulateFutureObstacles(move, mySnake);
        
        // Check if we'll have enough space
        int futureSpace = calculateReachableSpace(newHead, futureObstacles, mySnake.length);
        return futureSpace >= Math.max(MIN_SAFE_SPACE, mySnake.length * 0.7);
    }
    
    private Set<Point> simulateFutureObstacles(int myMove, Snake mySnake) {
        Set<Point> futureObs = new HashSet<>(obstacles);
        
        // Add my new head
        Point newHead = getNewPosition(mySnake.head(), myMove);
        futureObs.add(newHead);
        
        // Remove my old tail (simulate movement) only if I will NOT grow this turn
        if (!willGrow(mySnake, newHead)) {
            futureObs.remove(mySnake.tail());
        }
        
        // Predict enemy movements
        for (int i = 0; i < snakes.length; i++) {
            if (i != mySnakeNum && snakes[i].alive) {
                // Simple prediction: assume enemies move toward apple or randomly
                Point enemyHead = snakes[i].head();
                Integer enemyMove = predictEnemyMove(snakes[i]);
                if (enemyMove != null) {
                    Point enemyNewHead = getNewPosition(enemyHead, enemyMove);
                    futureObs.add(enemyNewHead);
                    // Remove enemy tail only if the enemy is not expected to grow this turn
                    if (!enemyNewHead.equals(apple)) {
                        futureObs.remove(snakes[i].tail());
                    }
                }
            }
        }
        
        return futureObs;
    }
    
    private Integer predictEnemyMove(Snake enemy) {
        // Simple prediction: move toward apple if possible
        List<Integer> possible = new ArrayList<>();
        for (int move = 0; move < 4; move++) {
            Point newPos = getNewPosition(enemy.head(), move);
            if (isInBounds(newPos) && !obstacles.contains(newPos)) {
                possible.add(move);
            }
        }
        
        if (possible.isEmpty()) return null;
        
        // Prefer moves toward apple
        int bestMove = possible.get(0);
        int bestDist = Integer.MAX_VALUE;
        
        for (int move : possible) {
            Point newPos = getNewPosition(enemy.head(), move);
            int dist = newPos.manhattan(apple);
            if (dist < bestDist) {
                bestDist = dist;
                bestMove = move;
            }
        }
        
        return bestMove;
    }
    
    private boolean isPathSafe(int move, Snake mySnake) {
        Point newHead = getNewPosition(mySnake.head(), move);
        Set<Point> futureObs = simulateFutureObstacles(move, mySnake);
        int space = calculateReachableSpace(newHead, futureObs, mySnake.length);
        return space >= Math.max(MIN_SAFE_SPACE, mySnake.length);
    }
    
    private Integer findKillMove(Snake mySnake, List<Integer> moves) {
        // Look for opportunities to trap smaller snakes
        for (int i = 0; i < snakes.length; i++) {
            if (i != mySnakeNum && snakes[i].alive && snakes[i].length < mySnake.length) {
                Point enemyHead = snakes[i].head();
                
                for (int move : moves) {
                    Point myNewHead = getNewPosition(mySnake.head(), move);
                    
                    // Check if we can move to block the enemy
                    if (myNewHead.manhattan(enemyHead) == 1) {
                        // Check if enemy has limited escape routes
                        if (countEnemyEscapeRoutes(snakes[i]) <= 1) {
                            return move;
                        }
                    }
                }
            }
        }
        return null;
    }
    
    private int countEnemyEscapeRoutes(Snake enemy) {
        int escapeRoutes = 0;
        for (int move = 0; move < 4; move++) {
            Point newPos = getNewPosition(enemy.head(), move);
            if (isInBounds(newPos) && !obstacles.contains(newPos)) {
                escapeRoutes++;
            }
        }
        return escapeRoutes;
    }
    
    private int getOptimizedSurvivalMove(Snake mySnake, List<Integer> moves) {
        if (moves.isEmpty()) return 5;
        
        int bestMove = moves.get(0);
        double bestScore = -Double.MAX_VALUE;
        for (int move : moves) {
            Point newPos = getNewPosition(mySnake.head(), move);
            double score = evaluateSurvivalPosition(newPos, mySnake, move);

            if (score > bestScore) {
                bestScore = score;
                bestMove = move;
            }
        }

        debug("getOptimizedSurvivalMove: chosen=" + bestMove + " score=" + bestScore + " moves=" + moves);
        return convertToRelative(bestMove, mySnake);
    }
    
    private double evaluateSurvivalPosition(Point pos, Snake mySnake, int move) {
        if (!isInBounds(pos)) return -10000;
        
        double score = 0;
        
        // Space evaluation (most important)
        Set<Point> futureObs = simulateFutureObstacles(move, mySnake);
        int space = calculateReachableSpace(pos, futureObs, mySnake.length);
        score += space * 3.0;
        
        // Danger avoidance from heat map
        score -= heatMap.getOrDefault(pos, 0) * 2.0;
        
        // Center preference (weaker than space)
        Point center = new Point(width / 2, height / 2);
        score -= pos.manhattan(center) * 0.5;
        
        // Apple proximity (only if safe)
        if (shouldChaseApple(calculateAppleValue(), mySnake)) {
            score -= pos.manhattan(apple) * 0.3;
        }
        
        // Wall distance bonus
        int wallDist = Math.min(pos.x, Math.min(pos.y, Math.min(width - pos.x - 1, height - pos.y - 1)));
        score += wallDist * 0.2;
        
        return score;
    }
    
    private int calculateReachableSpace(Point start, Set<Point> obs, int minRequired) {
        if (!isInBounds(start) || obs.contains(start)) return 0;
        
        Set<Point> visited = new HashSet<>();
        Queue<Point> queue = new LinkedList<>();
        queue.add(start);
        visited.add(start);
        
        int[] dx = {0, 0, -1, 1};
        int[] dy = {-1, 1, 0, 0};
        
        int limit = Math.max(minRequired * 3, 100); // Increased for better evaluation
        
        while (!queue.isEmpty() && visited.size() < limit) {
            Point current = queue.poll();
            
            for (int i = 0; i < 4; i++) {
                Point neighbor = new Point(current.x + dx[i], current.y + dy[i]);
                
                if (isInBounds(neighbor) && !obs.contains(neighbor) && !visited.contains(neighbor)) {
                    visited.add(neighbor);
                    queue.add(neighbor);
                }
            }
        }
        
        return visited.size();
    }
    
    // ======= KEEP YOUR EXISTING UTILITY METHODS =======
    private List<Integer> getPossibleMoves(Snake mySnake) {
        List<Integer> possible = new ArrayList<>();
        Point head = mySnake.head();
        
        for (int move = 0; move < 4; move++) {
            Point newPos = getNewPosition(head, move);

            if (!isInBounds(newPos)) continue;

            // If moving into own tail: allow it only if the tail will vacate (i.e., we won't grow)
            if (mySnake.tail() != null && newPos.equals(mySnake.tail())) {
                if (!willGrow(mySnake, newPos) && !obstacles.contains(newPos)) {
                    possible.add(move);
                }
                continue;
            }

            if (isValidMove(newPos, mySnake)) {
                possible.add(move);
            }
        }
        return possible;
    }

    // Return true if snake would grow when moving its head to newHead (apple at that position)
    private boolean willGrow(Snake snake, Point newHead) {
        return apple != null && newHead.equals(apple);
    }

    // Lightweight debug logger to stderr (so stdout remains the move)
    private void debug(String s) {
        if (DEBUG) System.err.println(s);
    }

    private List<Integer> filterSafeMoves(List<Integer> possibleMoves, Snake mySnake) {
        List<Integer> safeMoves = new ArrayList<>();
        for (int move : possibleMoves) {
            Point newPos = getNewPosition(mySnake.head(), move);
            if (!willCauseHeadOnCollision(newPos, mySnake)) {
                safeMoves.add(move);
            }
        }
        return safeMoves;
    }

    private boolean willCauseHeadOnCollision(Point newPos, Snake mySnake) {
        for (Snake s : snakes) {
            if (s != mySnake && s.alive && s.length >= mySnake.length) {
                for (int move = 0; move < 4; move++) {
                    Point theirNewPos = getNewPosition(s.head(), move);
                    if (theirNewPos.equals(newPos)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean isValidMove(Point pos, Snake mySnake) {
        return isInBounds(pos) && !obstacles.contains(pos) && !isOwnBody(pos, mySnake);
    }

    private boolean isOwnBody(Point pos, Snake mySnake) {
        for (Point part : mySnake.body) {
            if (pos.equals(part)) {
                return true;
            }
        }
        return false;
    }

    private boolean isInBounds(Point pos) {
        return pos.x >= 0 && pos.x < width && pos.y >= 0 && pos.y < height;
    }

    private Point getNewPosition(Point current, int move) {
        switch (move) {
            case 0: return new Point(current.x, current.y - 1);
            case 1: return new Point(current.x, current.y + 1);
            case 2: return new Point(current.x - 1, current.y);
            case 3: return new Point(current.x + 1, current.y);
            default: return current;
        }
    }
    
    private int getMoveFromTo(Point from, Point to) {
        if (to.x == from.x && to.y == from.y - 1) return 0;
        if (to.x == from.x && to.y == from.y + 1) return 1;
        if (to.x == from.x - 1 && to.y == from.y) return 2;
        if (to.x == from.x + 1 && to.y == from.y) return 3;
        return 5;
    }

    private int convertToRelative(int absoluteMove, Snake mySnake) {
        if (mySnake.body.size() < 2) return 5;
        
        Point head = mySnake.head();
        Point neck = mySnake.neck();
        int currentDir = getDirection(neck, head);
        
        if (absoluteMove == currentDir) return 5;
        if ((currentDir == 0 && absoluteMove == 2) || (currentDir == 2 && absoluteMove == 1) ||
            (currentDir == 1 && absoluteMove == 3) || (currentDir == 3 && absoluteMove == 0)) return 4;
        if ((currentDir == 0 && absoluteMove == 3) || (currentDir == 3 && absoluteMove == 1) ||
            (currentDir == 1 && absoluteMove == 2) || (currentDir == 2 && absoluteMove == 0)) return 6;
        
        return 5;
    }

    private int getDirection(Point from, Point to) {
        if (to.y < from.y) return 0;
        if (to.y > from.y) return 1;
        if (to.x < from.x) return 2;
        return 3;
    }
}