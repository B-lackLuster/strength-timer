package com.strengthtimer.app;
import android.content.*;
import org.json.*;
import java.util.*;

final class Store {
    static android.content.SharedPreferences prefs(Context c) { return c.getSharedPreferences("strength",0); }
    static JSONArray items(List<Workout.Item> list) {
        JSONArray a=new JSONArray();
        for(Workout.Item i:list) try { a.put(new JSONObject().put("name",i.name).put("seconds",i.seconds).put("sets",i.sets).put("small",i.smallRest).put("large",i.bigRest).put("rest",i.rest).put("big",i.big).put("manual",i.manual).put("repetitions",i.repetitions)); }catch(JSONException ignored){}
        return a;
    }
    static List<Workout.Item> parse(JSONArray a) throws JSONException {
        List<Workout.Item> list=new ArrayList<>();
        for(int n=0;n<a.length();n++) { JSONObject o=a.getJSONObject(n); Workout.Item i=new Workout.Item(o.getString("name"),o.getInt("seconds"),o.getInt("sets"),o.getInt("small"),o.getInt("large"));i.rest=o.optBoolean("rest");i.big=o.optBoolean("big");i.manual=!i.rest&&o.optBoolean("manual",false);i.repetitions=o.optInt("repetitions",12);list.add(i); }
        return list;
    }
    static PlanBook openBook(Context c) {
        SharedPreferences p=prefs(c);
        List<Workout.Item> current=null;
        try {
            String value=p.getString("plan",null);
            if(value!=null) current=parse(new JSONArray(value));
        } catch(Exception ignored) {}
        Map<String,List<Workout.Item>> saved=new LinkedHashMap<>();
        JSONObject raw=plans(c);
        Iterator<String> keys=raw.keys();
        while(keys.hasNext()) {
            String k=keys.next();
            try { saved.put(k,parse(raw.getJSONArray(k))); } catch(Exception ignored) {}
        }
        return PlanBook.open(current,saved,p.contains("active_plan"),p.getString("active_plan",""),p.getString("active_template",""));
    }
    static List<Workout.Item> load(Context c) { return PlanBook.copyList(openBook(c).current); }
    static void save(Context c,List<Workout.Item> list) {
        PlanBook book=openBook(c);
        boolean synced=book.updateCurrent(list);
        SharedPreferences.Editor ed=prefs(c).edit()
                .putString("plan",items(book.current).toString())
                .putString("active_plan",book.activePlan==null?"":book.activePlan)
                .putString("active_template",book.activeTemplate==null?"":book.activeTemplate);
        if(synced) {
            try {
                JSONObject saved=plans(c);
                saved.put(book.activePlan,items(book.current));
                ed.putString("plans",saved.toString());
            } catch(JSONException ignored) {}
        }
        ed.apply();
    }
    static JSONObject plans(Context c) {
        try { return new JSONObject(prefs(c).getString("plans","{}")); }
        catch(JSONException e) { return new JSONObject(); }
    }
    static void savePlan(Context c,String name,List<Workout.Item> list) throws JSONException {
        PlanBook book=openBook(c);
        book.saveAs(name,list);
        JSONObject saved=plans(c);
        saved.put(name,items(book.current));
        prefs(c).edit()
                .putString("plan",items(book.current).toString())
                .putString("plans",saved.toString())
                .putString("active_plan",name)
                .putString("active_template","")
                .apply();
    }
    static List<Workout.Item> switchToSavedPlan(Context c,String name) throws JSONException {
        PlanBook book=openBook(c);
        if(!book.saved.containsKey(name)) throw new JSONException("Missing plan: "+name);
        String previous=book.activePlan;
        boolean prevSynced=book.syncActive();
        List<Workout.Item> prevItems=prevSynced&&previous!=null?PlanBook.copyList(book.saved.get(previous)):null;
        List<Workout.Item> loaded=book.switchToSaved(name);
        SharedPreferences.Editor ed=prefs(c).edit()
                .putString("plan",items(loaded).toString())
                .putString("active_plan",name)
                .putString("active_template","");
        if(prevItems!=null) {
            try {
                JSONObject saved=plans(c);
                saved.put(previous,items(prevItems));
                ed.putString("plans",saved.toString());
            } catch(JSONException ignored) {}
        }
        ed.apply();
        return loaded;
    }
    static List<Workout.Item> switchToTemplate(Context c,String templateName) {
        PlanBook book=openBook(c);
        String previous=book.activePlan;
        boolean prevSynced=book.syncActive();
        List<Workout.Item> prevItems=prevSynced&&previous!=null?PlanBook.copyList(book.saved.get(previous)):null;
        List<Workout.Item> loaded=book.switchToTemplate(templateName);
        SharedPreferences.Editor ed=prefs(c).edit()
                .putString("plan",items(loaded).toString())
                .putString("active_plan","")
                .putString("active_template",templateName);
        if(prevItems!=null) {
            try {
                JSONObject saved=plans(c);
                saved.put(previous,items(prevItems));
                ed.putString("plans",saved.toString());
            } catch(JSONException ignored) {}
        }
        ed.apply();
        return loaded;
    }
    static void deletePlan(Context c,String name) {
        PlanBook book=openBook(c);
        book.deleteSaved(name);
        JSONObject saved=plans(c);
        saved.remove(name);
        prefs(c).edit()
                .putString("plans",saved.toString())
                .putString("active_plan",book.activePlan==null?"":book.activePlan)
                .putString("active_template",book.activeTemplate==null?"":book.activeTemplate)
                .apply();
    }
    static String activePlan(Context c) { return openBook(c).activePlan; }
    static String activeTemplate(Context c) { return openBook(c).activeTemplate; }
    static synchronized JSONArray history(Context c) {
        try{
            JSONArray records=new JSONArray(prefs(c).getString("history","[]"));Set<String> ids=new HashSet<>();boolean changed=false;
            for(int n=0;n<records.length();n++){JSONObject entry=records.optJSONObject(n);if(entry==null)continue;String id=entry.optString("id","");if(id.isEmpty()||!ids.add(id)){id=UUID.randomUUID().toString();entry.put("id",id);ids.add(id);changed=true;}}
            if(changed)prefs(c).edit().putString("history",records.toString()).apply();return records;
        }catch(JSONException e){return new JSONArray();}
    }
    static synchronized int deleteHistory(Context c,Set<String> ids){
        JSONArray old=history(c),next=new JSONArray();int removed=0;
        for(int n=0;n<old.length();n++){JSONObject entry=old.optJSONObject(n);if(entry!=null&&ids.contains(entry.optString("id")))removed++;else next.put(old.opt(n));}
        if(removed>0)prefs(c).edit().putString("history",next.toString()).apply();return removed;
    }
    static synchronized void finish(Context c,Workout.Engine e,boolean complete) {
        try {
            JSONObject entry=new JSONObject().put("id",UUID.randomUUID().toString()).put("date",System.currentTimeMillis()).put("complete",complete).put("count",e.completed).put("skipped",e.skipped).put("seconds",e.trainedMillis/1000).put("counts",new JSONObject(e.counts));
            JSONArray old=history(c), next=new JSONArray();next.put(entry);for(int n=0;n<Math.min(old.length(),199);n++)next.put(old.get(n));
            prefs(c).edit().putString("history",next.toString()).remove("session").apply();
        }catch(JSONException ignored){}
    }
    static void session(Context c,Workout.Engine e,long now) {
        if(e==null||e.finished)return;
        try {
            JSONArray stages=new JSONArray();for(Workout.Stage s:e.stages)stages.put(new JSONObject().put("name",s.name).put("kind",s.kind).put("seconds",s.seconds).put("set",s.set).put("sets",s.sets).put("item",s.itemIndex).put("manual",s.manual).put("repetitions",s.repetitions));
            // JSONObject(Map) only accepts String keys, so the per-item counts are written entry by entry.
            JSONObject itemCounts=new JSONObject();for(Map.Entry<Integer,Integer> entry:e.itemCounts.entrySet())itemCounts.put(String.valueOf(entry.getKey()),entry.getValue());
            JSONObject o=new JSONObject().put("stages",stages).put("index",e.index).put("remaining",e.remaining(now)).put("completed",e.completed).put("skipped",e.skipped).put("trained",e.trainedMillis).put("counts",new JSONObject(e.counts)).put("itemCounts",itemCounts).put("sessionId",e.sessionId).put("manualElapsed",e.manualElapsedMillis(now));
            prefs(c).edit().putString("session",o.toString()).apply();
        }catch(JSONException ignored){}
    }
    static Workout.Engine restore(Context c) {
        try {
            String raw=prefs(c).getString("session",null);if(raw==null)return null;JSONObject o=new JSONObject(raw);JSONArray a=o.getJSONArray("stages");List<Workout.Stage> stages=new ArrayList<>();
            for(int n=0;n<a.length();n++){JSONObject s=a.getJSONObject(n);Workout.Stage stage=new Workout.Stage(s.getString("name"),s.getString("kind"),s.getInt("seconds"),s.getInt("set"),s.getInt("sets"),s.getInt("item"));stage.manual=stage.exercise()&&s.optBoolean("manual",false);stage.repetitions=s.optInt("repetitions",12);stages.add(stage);}
            Workout.Engine e=new Workout.Engine(stages,android.os.SystemClock.elapsedRealtime());e.index=o.getInt("index");e.remaining=o.getLong("remaining");e.completed=o.getInt("completed");e.skipped=o.getInt("skipped");e.trainedMillis=o.getLong("trained");e.sessionId=o.optString("sessionId",e.sessionId);e.manualElapsed=o.optLong("manualElapsed",0);e.paused=true;
            // A stage index outside the saved timeline would crash every later launch; drop such a snapshot instead.
            if(e.index<0||e.index>=stages.size())throw new JSONException("Stage index out of range");
            JSONObject counts=o.getJSONObject("counts");Iterator<String> keys=counts.keys();while(keys.hasNext()){String k=keys.next();e.counts.put(k,counts.getInt(k));}
            JSONObject itemCounts=o.optJSONObject("itemCounts");
            if(itemCounts==null)e.rebuildItemCounts();
            else for(Iterator<String> items=itemCounts.keys();items.hasNext();){String k=items.next();try{e.itemCounts.put(Integer.parseInt(k),itemCounts.optInt(k));}catch(NumberFormatException ignored){}}
            return e;
        }catch(Exception e){prefs(c).edit().remove("session").apply();return null;}
    }
}
