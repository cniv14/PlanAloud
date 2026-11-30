package app.planaloud;

import android.content.*;
import android.view.View;
import android.widget.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.*;

public final class AgendaCollection extends RemoteViewsService {
    public RemoteViewsFactory onGetViewFactory(Intent i){return new Rows(getApplicationContext(),i.getData()!=null&&"list".equals(i.getData().getLastPathSegment()));}
    static final class Rows implements RemoteViewsFactory {
        private record Row(JSONObject schedule,boolean preview) {}
        final Context c;final boolean detailed;private volatile List<Row> rows=Collections.emptyList();
        Rows(Context c,boolean detailed){this.c=c;this.detailed=detailed;}
        public void onCreate(){}
        public void onDataSetChanged(){
            LocalDate today=LocalDate.now();
            Data db=Data.get(c);
            List<Row> loaded=new ArrayList<>();
            try {
                synchronized(db){
                    JSONArray current=db.dayTasks(today,false);
                    for(int i=0;i<current.length();i++)loaded.add(new Row(current.getJSONObject(i),false));
                    JSONArray upcoming=db.widgetSchedulePreviews(today);
                    for(int i=0;i<upcoming.length();i++)loaded.add(new Row(upcoming.getJSONObject(i),true));
                }
            } catch(Exception e){Diagnostics.record(c,"agenda-widget-rows",e);}
            rows=loaded;
        }
        public void onDestroy(){rows=Collections.emptyList();}
        public int getCount(){return rows.size();}
        public int getViewTypeCount(){return 1;}
        public long getItemId(int n){return n;}
        public boolean hasStableIds(){return false;}
        public RemoteViews getLoadingView(){return null;}
        public RemoteViews getViewAt(int n){
            List<Row> current=rows;
            if(n<0||n>=current.size())return null;
            Row item=current.get(n);
            JSONObject r=item.schedule();
            boolean preview=item.preview(),dark=AgendaWidget.dark(c);
            RemoteViews v=new RemoteViews(c.getPackageName(),detailed?R.layout.widget_item_detailed:R.layout.widget_item);
            WidgetCardStyle.apply(c,v,r,preview);
            boolean priority=!preview&&PriorityPattern.present(r);
            v.setViewVisibility(R.id.widget_priority_pattern,priority?View.VISIBLE:View.GONE);
            if(priority){WidgetImages.set(v,R.id.widget_priority_pattern,PriorityPattern.bitmap(r));v.setContentDescription(R.id.widget_priority_pattern,PriorityPattern.label(r));}
            v.setViewVisibility(R.id.widget_item_preview,preview?View.VISIBLE:View.GONE);
            v.setTextColor(R.id.widget_item_preview,dark?0xffecd2ff:0xff51328a);
            v.setViewVisibility(R.id.widget_item_done,preview?View.GONE:View.VISIBLE);
            v.setTextViewText(R.id.widget_item_title,r.optString("title"));
            String meta=DayAgenda.meta(r,LocalDate.now());
            if(preview&&r.optBoolean("all_day")&&!r.optString("start_at").isEmpty()){
                meta=PlanTime.start(r).format(DateTimeFormatter.ofPattern("M/d"))+" "+meta;
            }
            v.setTextViewText(R.id.widget_item_meta,meta);
            int ink=preview?(dark?0xffedf3f8:0xff1f2830):EventColors.ink(c,r);
            v.setTextColor(R.id.widget_item_title,ink);v.setTextColor(R.id.widget_item_meta,ink);v.setTextColor(R.id.widget_item_done,ink);
            Intent row=new Intent().putExtra("record_id",r.optString("id")).putExtra("series_id",r.optString("series_id")).putExtra("occurrence_date",r.optString("occurrence_date"));
            v.setOnClickFillInIntent(R.id.widget_item,row);v.setOnClickFillInIntent(R.id.widget_item_open,row);v.setOnClickFillInIntent(R.id.widget_item_done,new Intent(row).putExtra("complete",true));return v;
        }
    }
}
