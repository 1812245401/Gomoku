package com.gomoku;

import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** A shared opening has a single entry, even when it leads to many variations. */
final class AnnotationIndex extends StudyList<AnnotationIndex.Entry> {
    interface Open { void jump(int branch,int ply,boolean edit); }

    static final class Entry {
        final String key;
        final int branch;
        Entry(String key,int branch) { this.key=key; this.branch=branch; }
    }

    static List<Entry> entries(SgfIO.Game game) {
        HashSet<String> keys=new HashSet<>(game.notes.keySet());
        keys.addAll(game.marks.keySet());
        keys.addAll(game.titles.keySet());
        String current=game.key(game.moves,game.moves.size());
        TreeMap<String,Integer> leaves=new TreeMap<>();
        for (int i=0;i<game.alternatives.size();i++) {
            List<int[]> path=game.alternatives.get(i);
            leaves.put(game.key(path,path.size()),i);
        }
        // The first leaf at or above a prefix must start with it if the prefix
        // survives. No traversal of all 4096 possible plies for each annotation.
        List<Entry> found=new ArrayList<>(keys.size());
        for (String key:keys) {
            if (current.startsWith(key)) found.add(new Entry(key,-1));
            else {
                Map.Entry<String,Integer> leaf=leaves.ceilingEntry(key);
                if (leaf!=null && leaf.getKey().startsWith(key)) found.add(new Entry(key,leaf.getValue()));
            }
        }
        Collections.sort(found,(a,b) -> a.branch==b.branch
                ? Integer.compare(a.key.length(),b.key.length()) : Integer.compare(a.branch,b.branch));
        return found;
    }

    private final SgfIO.Game game;
    private final Open open;
    private final int cursor;

    AnnotationIndex(MainActivity owner,SgfIO.Game game,int cursor,Open open) {
        super(owner,entries(game),R.string.search_annotations,false);
        this.game=game;
        this.open=open;
        this.cursor=cursor;
        list.setAdapter(this);
        ((TextView)view.findViewById(R.id.libraryEmpty)).setText(R.string.no_annotations);
        dialog=new UiDialog.Builder(owner).title(owner.getString(R.string.annotation_count,getCount()))
                .panel(view,height).negative(owner.getString(R.string.close),null).show();
    }

    private static boolean contains(String text,String term) {
        return text!=null && (text.contains(term) || text.toLowerCase(Locale.ROOT).contains(term));
    }

    @Override boolean matches(Entry e,String term) {
        return contains(game.titles.get(e.key),term) || contains(game.notes.get(e.key),term)
                || contains(point(e),term);
    }

    private List<int[]> line(Entry e) {
        return e.branch<0 ? game.moves : game.alternatives.get(e.branch);
    }

    private String point(Entry e) {
        if (e.key.isEmpty()) return owner.getString(R.string.opening);
        int[] m=line(e).get(game.setup+e.key.length()-1);
        return m[0]<0 ? owner.getString(R.string.pass) : Coordinates.label(m[0],m[1]);
    }

    private void choose(Entry e,boolean edit) {
        dialog.dismiss();
        open.jump(e.branch,e.key.length(),edit);
    }

    // A single SGF comment can fill nearly the whole input budget.
    private static String excerpt(String text) {
        if (text.length()<=120) return text;
        return text.substring(0,Character.isHighSurrogate(text.charAt(119))?119:120)+"…";
    }

    @Override public View getView(int index,View reuse,ViewGroup parent) {
        View row=reuse==null ? owner.getLayoutInflater().inflate(R.layout.library_item,parent,false) : reuse;
        Entry e=getItem(index);
        int ply=e.key.length(),end=game.setup+ply;
        List<int[]> moves=line(e);
        SnapshotView mini=row.findViewById(R.id.mini);
        mini.setCells(SnapshotView.read(moves,end));
        String location=point(e);
        if (ply!=0) {
            int[] m=moves.get(end-1);
            if (m[0]>=0) mini.highlight(15*m[1]+m[0]);
            location=owner.getString(R.string.branch_start,ply,(m[2]==1?"黑 ":"白 ")+location);
        }
        String name=game.titles.get(e.key),note=game.notes.get(e.key);
        String path=e.branch<0 ? owner.getString(R.string.current_line) : owner.getString(R.string.branch_number,e.branch+1);
        if (game.marks.containsKey(e.key)) path+=owner.getString(R.string.mark_count,game.marks.get(e.key).size());
        TextView title=row.findViewById(R.id.title),details=row.findViewById(R.id.details);
        title.setText(name==null ? location : excerpt(name));
        title.setTextColor(owner.getResources().getColor(e.branch<0 && ply==cursor ? R.color.accent : R.color.ink));
        details.setText(note==null ? "" : excerpt(note));
        details.setEllipsize(TextUtils.TruncateAt.END);
        details.setVisibility(note==null ? View.GONE : View.VISIBLE);
        ((TextView)row.findViewById(R.id.date)).setText(name==null ? path : location+"  ·  "+path);
        TextView button=row.findViewById(R.id.recordMenu);
        button.setText(R.string.read_note);
        button.setContentDescription(owner.getString(R.string.read_note_at,location));
        button.setOnClickListener(v -> choose(e,true));
        row.setOnClickListener(v -> choose(e,false));
        return row;
    }
}
