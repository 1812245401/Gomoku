package com.gomoku;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** FF[4] Gomoku. A flat list per leaf makes switching and editing variations cheap.
 * Comments belong to a path, never a move number shared by unrelated variations. */
public final class SgfIO {
    static final int MAX_INPUT = 2 * 1024 * 1024;
    static final int MAX_LINES = 256;
    static final int MAX_ENTRIES = 65536;
    private static final String META = " PB PW BR WR BT WT DT EV RO RE PC SO US AN CP GC ON TM OT ";
    // Look only at root property identifiers. CA[...] inside a comment or
    // escaped label is ordinary text and must not override the real charset.
    private static String charset(byte[] data) {
        String header=new String(data,0,Math.min(32768,data.length),StandardCharsets.ISO_8859_1);
        int start=header.indexOf(';');
        int i=start<0 ? 0 : start+1;
        while(i<header.length()) {
            char c=header.charAt(i);
            if(c==';' || c=='(' || c==')')break;
            if(c=='[') {
                i++;
                while(i<header.length()) {
                    char q=header.charAt(i++);
                    if(q=='\\')i++;
                    else if(q==']')break;
                }
            } else if(Character.isLetter(c)) {
                int id=i++;
                while(i<header.length() && Character.isLetter(header.charAt(i)))i++;
                if(i-id!=2 || !header.regionMatches(true,id,"CA",0,2))continue;
                while(i<header.length() && Character.isWhitespace(header.charAt(i)))i++;
                if(i>=header.length() || header.charAt(i)!='[')break;
                int end=header.indexOf(']',i+1);
                if(end>i && end-i<48)return header.substring(i+1,end).trim();
                break;
            } else i++;
        }
        return "UTF-8";
    }
    private SgfIO() {}

    static String decode(byte[] bytes) {
        if (bytes.length > MAX_INPUT) throw new IllegalArgumentException("棋谱文件超过 2 MB");
        // Some desktop editors write UTF-16 without a BOM. The opening
        // parenthesis or whitespace is ASCII and exposes the byte order.
        Charset unicode = null;
        if (bytes.length >= 2) {
            if ((bytes[0] == -1 && bytes[1] == -2) || (bytes[0] == -2 && bytes[1] == -1))
                unicode = StandardCharsets.UTF_16;
            else if (bytes[0] == 0 && bytes[1] > 0) unicode = StandardCharsets.UTF_16BE;
            else if (bytes[0] > 0 && bytes[1] == 0) unicode = StandardCharsets.UTF_16LE;
            else if (bytes.length >= 3 && bytes[0] == -17 && bytes[1] == -69 && bytes[2] == -65)
                unicode = StandardCharsets.UTF_8;
        }
        if (unicode != null) {
            try { return unicode.newDecoder().decode(ByteBuffer.wrap(bytes)).toString(); }
            catch (CharacterCodingException e) { throw new IllegalArgumentException("文件文字编码不完整"); }
        }
        String encoding = charset(bytes);
        if (encoding.equalsIgnoreCase("GB2312") || encoding.equalsIgnoreCase("GBK")) encoding = "GB18030";
        for (String candidate : new String[]{encoding, "UTF-8", "GB18030", "Big5"}) {
            try {
                return Charset.forName(candidate).newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            } catch (IllegalArgumentException | CharacterCodingException ignored) {}
        }
        throw new IllegalArgumentException("无法读取文字编码，请转为 UTF-8 后重试");
    }

    static final class Game {
        final List<int[]> moves = new ArrayList<>();
        final List<List<int[]>> alternatives = new ArrayList<>();
        final Map<String,String> metadata = new LinkedHashMap<>();
        final Map<String,String> notes = new LinkedHashMap<>();
        final Map<String,String> titles = new LinkedHashMap<>();
        final Map<String,Map<Integer,String>> marks = new LinkedHashMap<>();
        int setup;
        boolean firstBlack = true;
        String rule, name;

        static boolean same(int[] a, int[] b) {
            return a[0] == b[0] && a[1] == b[1] && a[2] == b[2];
        }

        // Every point (including pass) and color has a unique non-surrogate code unit.
        boolean setupOnly() { return setup>0 && setup==moves.size() && alternatives.isEmpty(); }

        String key(List<int[]> line, int end) {
            StringBuilder path = new StringBuilder(end - setup);
            for (int i = setup; i < end; i++) {
                int[] m = line.get(i);
                path.append(Coordinates.encodeMove(m));
            }
            return path.toString();
        }

        String note(int count) { return notes.isEmpty() ? null : notes.get(key(moves, setup + count)); }
        String title(int count) { return title(moves,setup+count); }
        String title(List<int[]> line,int end) { return titles.isEmpty() ? null : titles.get(key(line,end)); }
        void title(int count,String value) {
            String path=key(moves,setup+count);
            if (value==null || value.trim().isEmpty()) titles.remove(path);
            else titles.put(path,value.trim());
        }
        Map<Integer,String> marks(int count) {
            if (marks.isEmpty()) return java.util.Collections.emptyMap();
            Map<Integer,String> at = marks.get(key(moves,setup+count));
            return at == null ? java.util.Collections.emptyMap() : at;
        }
        void mark(int count,Map<Integer,String> values) {
            String path = key(moves,setup+count);
            if (values.isEmpty()) marks.remove(path);
            else marks.put(path,new LinkedHashMap<>(values));
        }
        void note(int count, String text) {
            String path = key(moves, setup + count);
            if (text == null || text.trim().isEmpty()) notes.remove(path);
            else notes.put(path, text.trim());
        }

        // Only continuations of this exact path may be resumed. A matching
        // coordinate on a different branch is not the same position.
        int continuation(int end,int x,int y,int color) {
            for (int i=0;i<alternatives.size();i++) {
                List<int[]> line=alternatives.get(i);
                if (line.size()<=end)continue;
                int[] move=line.get(end);
                if (move[0]==x && move[1]==y && move[2]==color && matches(moves,line,end))return i;
            }
            return -1;
        }

        int continuation(List<int[]> next) {
            for (int i=0;i<alternatives.size();i++)
                if (matches(next,alternatives.get(i),next.size()))return i;
            return -1;
        }

        private static boolean matches(List<int[]> a,List<int[]> b,int end) {
            if(a.size()<end || b.size()<end)return false;
            for(int i=end-1;i>=0;i--)if(!same(a.get(i),b.get(i)))return false;
            return true;
        }

        // Index zero is the active line. A pass still counts as a choice.
        int[] junction(int count,int color) {
            int end=setup+count;
            if (alternatives.isEmpty() || end>=moves.size())return null;
            int[] current=moves.get(end);
            if (current[2]!=color)return null;
            int[] points=null;
            int size=1;
            for (List<int[]> line:alternatives) {
                if (line.size()<=end)continue;
                int[] m=line.get(end);
                if (m[2]!=color || same(m,current) || !matches(moves,line,end))continue;
                if (points==null) {
                    points=new int[alternatives.size()+1];
                    points[0]=current[0]<0 ? Coordinates.PASS : current[1]*15+current[0];
                }
                int p=m[0]<0 ? Coordinates.PASS : m[1]*15+m[0];
                boolean duplicate=false;
                for (int k=1;k<size;k++) if (points[k]==p) { duplicate=true;break; }
                if (!duplicate)points[size++]=p;
            }
            return points==null ? null : java.util.Arrays.copyOf(points,size);
        }

        boolean fits(int currentSize) {
            int count = currentSize;
            for (List<int[]> line : alternatives) count += line.size();
            return count <= MAX_ENTRIES;
        }

        // Keep shared ancestors and every annotation still reachable from a surviving leaf.
        // Only the leaf keys are materialized, even for a study with thousands of passes.
        void prune(java.util.BitSet remove) {
            for (int i=alternatives.size()-1;i>=0;i--) if (remove.get(i)) alternatives.remove(i);
            java.util.TreeSet<String> leaves = new java.util.TreeSet<>();
            leaves.add(key(moves,moves.size()));
            for (List<int[]> line : alternatives) leaves.add(key(line,line.size()));
            detach(notes,leaves);
            detach(titles,leaves);
            detach(marks,leaves);
        }

        private static void detach(Map<String,?> map,java.util.TreeSet<String> leaves) {
            java.util.Iterator<String> it=map.keySet().iterator();
            while (it.hasNext()) {
                String path=it.next(), leaf=leaves.ceiling(path);
                if (leaf==null || !leaf.startsWith(path)) it.remove();
            }
        }

        boolean archive(List<int[]> line, int nextSize) {
            int count = line.size();
            for (List<int[]> other : alternatives) {
                if (prefix(line, other) == line.size()) return fits(nextSize);
                count += other.size();
            }
            if (alternatives.size() >= MAX_LINES - 1 || count > MAX_ENTRIES - nextSize) return false;
            alternatives.add(new ArrayList<>(line));
            return true;
        }

        static int prefix(List<int[]> a, List<int[]> b) {
            int i = 0;
            while (i < a.size() && i < b.size() && same(a.get(i), b.get(i))) i++;
            return i;
        }

        void select(int index) {
            List<int[]> selected = alternatives.set(index, new ArrayList<>(moves));
            moves.clear();
            moves.addAll(selected);
        }

        // Only positions with an actual annotation can match. This index is
        // shared by the cursor and writer; paths still distinguish variations.
        java.util.BitSet annotationPlies() {
            java.util.BitSet depths=new java.util.BitSet();
            for (String path:notes.keySet()) depths.set(path.length());
            for (String path:titles.keySet()) depths.set(path.length());
            for (String path:marks.keySet()) depths.set(path.length());
            return depths;
        }

        boolean annotated() { return !titles.isEmpty() || !notes.isEmpty() || !marks.isEmpty(); }

        boolean needsExtras() {
            return !metadata.isEmpty() || annotated() || !alternatives.isEmpty();
        }
    }

    public static List<int[]> parse(String text) { return parseGame(text).moves; }
    public static String readRule(String text) { return parseGame(text).rule; }
    public static String readGameName(String text) { return parseGame(text).name; }

    static Game parseGame(String text) { return new Reader(text).read(); }

    static List<Game> collection(String text) {
        Reader reader = new Reader(text);
        List<Game> result = new ArrayList<>();
        do {
            if (result.size() >= 256) throw new IllegalArgumentException("棋谱集合过大");
            result.add(reader.read());
        } while (reader.peek() != 0);
        return result;
    }

    private static final class Reader {
        final String text;
        Game game;
        final List<int[]> path = new ArrayList<>();
        final byte[] grid = new byte[225];
        final Map<String,StringBuilder> joined = new LinkedHashMap<>();
        int pos, entries, comments, nodes, markCount;
        boolean setupDone, explicitTurn;

        Reader(String text) {
            if (text == null || text.length() > MAX_INPUT) throw new IllegalArgumentException("棋谱为空或过大");
            int end=text.length();
            while (end>0 && text.charAt(end-1)==0) end--;
            int nul=text.indexOf(0);
            if (nul>=0 && nul<end) throw new IllegalArgumentException("棋谱含无效分隔符");
            this.text = text.substring(0,end);
        }

        Game read() {
            game = new Game();
            setupDone = explicitTurn = false;
            path.clear();
            java.util.Arrays.fill(grid, (byte)0);
            if (peek() == '\uFEFF') pos++;
            tree(0);
            for (Map.Entry<String,StringBuilder> entry : joined.entrySet())
                game.notes.put(entry.getKey(),entry.getValue().toString());
            joined.clear();
            if (game.moves.isEmpty() && !game.needsExtras() && (game.name==null || game.name.trim().isEmpty()))
                throw new IllegalArgumentException("未找到着法、摆子或棋谱信息");
            return game;
        }

        void tree(int depth) {
            if (depth > MAX_LINES || peek() != '(') throw new IllegalArgumentException("棋谱分支错误或过深");
            pos++;
            if (peek() != ';') throw new IllegalArgumentException("缺少棋谱节点");
            int start = path.size();
            while (peek() == ';') {
                pos++;
                if (++nodes > MAX_ENTRIES) throw new IllegalArgumentException("节点过多");
                node(depth);
            }
            finishSetup(0);
            if (peek() == '(') {
                do { tree(depth + 1); } while (peek() == '(');
            } else {
                entries += path.size();
                if (entries > MAX_ENTRIES || game.alternatives.size() >= MAX_LINES - 1)
                    throw new IllegalArgumentException("变化过多，请拆分棋谱");
                boolean numbered = false;
                for (int[] m : path) if (m[3] > 0) { numbered = true; break; }
                List<int[]> line = new ArrayList<>(path.size());
                for (int i = 0; i < path.size(); i++) {
                    int[] m = path.get(i);
                    line.add(numbered || i < game.setup ? m : new int[]{m[0],m[1],m[2],i - game.setup + 1});
                }
                if (game.moves.isEmpty()) game.moves.addAll(line);
                else game.alternatives.add(line);
            }
            if (peek() != ')') throw new IllegalArgumentException("棋谱括号不完整");
            pos++;
            while (path.size() > start) {
                int[] m = path.remove(path.size() - 1);
                if (m[0] >= 0) grid[15*m[1]+m[0]] = 0;
            }
        }

        void finishSetup(int first) {
            if (setupDone) return;
            setupDone = true;
            for (int p = 0; p < 225; p++) if (grid[p] != 0)
                path.add(new int[]{p%15,p/15,grid[p],0});
            game.setup = path.size();
            if (!explicitTurn) game.firstBlack = first == 0 ? GamePosition.guessBlack(path) : first == 1;
        }

        void node(int depth) {
            int color = 0, number = 0, p = -1;
            String comment = null, title = null;
            Map<Integer,String> annotations = null;
            while (Character.isLetter(peek())) {
                int start = pos;
                while (pos < text.length() && Character.isLetter(text.charAt(pos))) pos++;
                String key = text.substring(start, pos).toUpperCase(Locale.US);
                String first = value();
                String v = first.trim();
                switch (key) {
                    case "GM":
                        if (!v.equals("1") && !v.equals("4")) throw new IllegalArgumentException("此文件不是五子棋棋谱");
                        break;
                    case "SZ":
                        if (!v.equals("15") && !v.equals("15:15")) throw new IllegalArgumentException("仅支持 15 路棋盘");
                        break;
                    case "GN": game.name = first; break;
                    case "RU": game.rule = v; break;
                    case "PL":
                        if (setupDone || !(v.equalsIgnoreCase("B") || v.equalsIgnoreCase("W")))
                            throw new IllegalArgumentException("不支持中途更改行棋方");
                        explicitTurn = true;
                        game.firstBlack = v.equalsIgnoreCase("B");
                        break;
                    case "AB": case "AW": case "AE":
                        if (setupDone || depth > 0) throw new IllegalArgumentException("仅支持开局摆子");
                        setupPoints(key, v);
                        while (peek() == '[') setupPoints(key, value().trim());
                        break;
                    case "B": case "W":
                        if (color != 0 || peek() == '[') throw new IllegalArgumentException("单节点多手");
                        color = key.equals("B") ? 1 : 2;
                        p = v.isEmpty() || v.equals("tt") ? -1 : point(v);
                        break;
                    case "C": comment = first; break;
                    case "N": title = v.replace('\n',' ').replace('\r',' '); break;
                    case "LB": case "TR": case "MA": case "CR": case "SQ":
                        if (annotations == null) annotations = new LinkedHashMap<>();
                        mark(annotations,key,first);
                        while (peek() == '[') mark(annotations,key,value());
                        break;
                    case "MN":
                        try { number = Integer.parseInt(v); }
                        catch (NumberFormatException e) { throw new IllegalArgumentException("手序号无效"); }
                        if (number < 0) throw new IllegalArgumentException("手序号越界");
                        break;
                    default:
                        if (depth == 0 && META.contains(" " + key + " ")) game.metadata.put(key, first);
                }
                while (peek() == '[') value();
            }
            if (color != 0) {
                finishSetup(color);
                if (!explicitTurn && game.moves.isEmpty() && path.size()==game.setup) game.firstBlack=color==1;
                if (path.size() >= GamePosition.LIMIT) throw new IllegalArgumentException("棋谱手数过多");
                if (p >= 0 && grid[p] != 0) throw new IllegalArgumentException("重复落子");
                if (p >= 0) grid[p] = (byte)color;
                path.add(new int[]{p < 0 ? -1 : p%15,p < 0 ? -1 : p/15,color,number});
            }
            String k=(title!=null && !title.isEmpty() || annotations!=null && !annotations.isEmpty()
                    || comment!=null && !comment.isEmpty()) ? game.key(path,path.size()) : null;
            if (title != null && !title.isEmpty()) {
                comments+=k.length()+title.length();
                if (comments>MAX_INPUT) throw new IllegalArgumentException("棋谱注释过多");
                game.titles.put(k,title);
            }
            if (annotations != null && !annotations.isEmpty()) {
                comments += k.length();
                if (comments > MAX_INPUT) throw new IllegalArgumentException("棋盘标记过多");
                Map<Integer,String> existing = game.marks.get(k);
                if (existing == null) game.marks.put(k,annotations);
                else existing.putAll(annotations);
            }
            if (comment != null && !comment.isEmpty()) {
                comments += k.length() + comment.length();
                if (comments > MAX_INPUT) throw new IllegalArgumentException("棋谱注释过多");
                String prev = game.notes.get(k);
                if (prev == null) game.notes.put(k,comment);
                else {
                    // Many annotation-only nodes can refer to the very same move.
                    StringBuilder merged = joined.get(k);
                    if (merged == null) {
                        merged = new StringBuilder(prev);
                        joined.put(k,merged);
                    }
                    merged.append('\n').append(comment);
                }
            }
        }

        void mark(Map<Integer,String> out,String shape,String value) {
            if (value.isEmpty()) return;
            if ("LB".equals(shape)) {
                if (value.length() < 4 || value.charAt(2) != ':')
                    throw new IllegalArgumentException("棋盘标签格式有误");
                int p = point(value.substring(0,2));
                out.put(p,"LB:" + value.substring(3));
                markCount++;
            } else {
                int a = point(value.length() == 5 && value.charAt(2) == ':' ? value.substring(0,2) : value);
                int b = value.length() == 5 ? point(value.substring(3)) : a;
                if (a%15 > b%15 || a/15 > b/15) throw new IllegalArgumentException("棋盘标记范围无效");
                for (int y=a/15;y<=b/15;y++) for (int x=a%15;x<=b%15;x++) {
                    out.put(y*15+x,shape);
                    markCount++;
                }
            }
            if (markCount > 32768) throw new IllegalArgumentException("棋盘标记过多，请拆分棋谱");
        }

        void setupPoints(String key, String v) {
            if (v.isEmpty()) return;
            int a = point(v.length() == 5 && v.charAt(2) == ':' ? v.substring(0,2) : v);
            int b = v.length() == 5 ? point(v.substring(3)) : a;
            if (a%15 > b%15 || a/15 > b/15) throw new IllegalArgumentException("摆子范围无效");
            byte c = (byte)(key.equals("AB") ? 1 : key.equals("AW") ? 2 : 0);
            for (int y = a/15; y <= b/15; y++)
                for (int x = a%15; x <= b%15; x++) grid[15*y+x] = c;
        }

        int point(String v) {
            if (v.length() != 2) throw new IllegalArgumentException("无效坐标");
            int x = v.charAt(0)-'a', y = v.charAt(1)-'a';
            if (x < 0 || x >= 15 || y < 0 || y >= 15) throw new IllegalArgumentException("坐标越界");
            return 15*y+x;
        }

        char peek() {
            while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) pos++;
            return pos < text.length() ? text.charAt(pos) : 0;
        }

        String value() {
            if (peek() != '[') throw new IllegalArgumentException("属性缺少值");
            pos++;
            StringBuilder out = new StringBuilder();
            while (pos < text.length()) {
                char c = text.charAt(pos++);
                if (c == ']') return out.toString();
                if (c == '\\' && pos < text.length()) {
                    c = text.charAt(pos++);
                    if (c == '\n' || c == '\r') {
                        if (pos < text.length() && text.charAt(pos) == (c == '\n' ? '\r' : '\n')) pos++;
                        continue;
                    }
                }
                out.append(c);
            }
            throw new IllegalArgumentException("未闭合的属性值");
        }
    }

    public static String generate(List<int[]> moves, String name, String black, String white,
                                  String date, boolean renju) {
        Game game = new Game();
        game.moves.addAll(moves);
        game.metadata.put("PB", black);
        game.metadata.put("PW", white);
        if (date != null) game.metadata.put("DT", date.trim().split(" ")[0]);
        return generate(game, name, renju);
    }

    static String generate(Game game, String title, boolean renju) {
        StringBuilder out = new StringBuilder("(;GM[4]FF[4]CA[UTF-8]AP[Yiyan:2.0]SZ[15]");
        property(out,"RU", renju ? "renju" : "freestyle");
        property(out,"GN",title);
        for (Map.Entry<String,String> e : game.metadata.entrySet())
            if (META.contains(" " + e.getKey() + " ")) property(out,e.getKey(),e.getValue());
        for (int c = 1; c <= 2; c++) {
            boolean started = false;
            for (int i = 0; i < game.setup; i++) {
                int[] move = game.moves.get(i);
                if (move[2] != c) continue;
                if (!started) out.append(c == 1 ? "AB" : "AW");
                started = true;
                coordinates(out,move);
            }
        }
        // A problem's specified player can differ from the first recorded move.
        // Keep it when selecting a white-first variation as the new main line.
        if (game.setup>0 || !game.firstBlack || !game.moves.isEmpty() && game.moves.get(0)[2]==2)
            property(out,"PL",game.firstBlack ? "B" : "W");
        annotate(out,game,"");
        List<List<int[]>> lines = new ArrayList<>();
        lines.add(game.moves);
        lines.addAll(game.alternatives);
        writeLines(out, game, lines, game.setup,game.annotationPlies());
        return out.append("\n)\n").toString();
    }

    private static void writeLines(StringBuilder out, Game game, List<List<int[]>> lines, int from,java.util.BitSet annotated) {
        List<int[]> first = lines.get(0);
        int common = first.size();
        for (int i = 1; i < lines.size(); i++) common = Math.min(common, Game.prefix(first, lines.get(i)));
        // Keep a single encoded prefix per segment, not one per move. Long
        // game records often contain a few notes among thousands of plies.
        int at=annotated.nextSetBit(from-game.setup+1);
        String path=at>=0 && at<=common-game.setup ? game.key(first,common) : null;
        for (int i = from; i < common; i++) {
            int[] move = first.get(i);
            out.append('\n').append(';').append(move[2] == 1 ? 'B' : 'W');
            coordinates(out,move);
            if (move.length > 3 && move[3] > 0) out.append("MN[").append(move[3]).append(']');
            if (i+1-game.setup==at) {
                annotate(out,game,path.substring(0,at));
                at=annotated.nextSetBit(at+1);
            }
        }
        if (lines.size() == 1) return;
        Map<Integer,List<List<int[]>>> groups = new LinkedHashMap<>();
        for (List<int[]> line : lines) {
            if (line.size() == common) continue;
            int[] m = line.get(common);
            int n = 256*m[2] + m[0] + 15*m[1];
            List<List<int[]>> group = groups.get(n);
            if (group == null) {
                group = new ArrayList<>();
                groups.put(n,group);
            }
            group.add(line);
        }
        for (List<List<int[]>> group : groups.values()) {
            out.append("\n(");
            writeLines(out,game,group,common,annotated);
            out.append(')');
        }
    }

    private static final String[] SHAPES = {"TR","CR","SQ","MA","LB"};

    private static void annotate(StringBuilder out,Game game,String key) {
        property(out,"N",game.titles.get(key));
        property(out,"C",game.notes.get(key));
        Map<Integer,String> marks = game.marks.get(key);
        if (marks == null) return;
        for (String shape : SHAPES) {
            boolean start = true;
            for (Map.Entry<Integer,String> mark : marks.entrySet()) {
                String value = mark.getValue();
                boolean label = value.startsWith("LB:");
                if (!(label ? "LB" : value).equals(shape)) continue;
                if (start) { out.append(shape); start = false; }
                int p = mark.getKey();
                out.append('[').append((char)('a'+p%15)).append((char)('a'+p/15));
                if (label) out.append(':').append(value.substring(3)
                        .replace("\\","\\\\").replace("]","\\]").replace(":","\\:"));
                out.append(']');
            }
        }
    }

    private static void coordinates(StringBuilder out, int[] move) {
        out.append('[');
        if (move[0] >= 0) out.append((char)('a' + move[0])).append((char)('a' + move[1]));
        out.append(']');
    }

    private static void property(StringBuilder out, String key, String value) {
        if (value == null || value.isEmpty()) return;
        out.append(key).append('[').append(value.replace("\\","\\\\").replace("]","\\]")).append(']');
    }
}
