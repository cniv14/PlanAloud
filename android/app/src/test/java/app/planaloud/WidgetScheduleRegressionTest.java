package app.planaloud;

import android.app.Application;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.*;
import java.time.*;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowPendingIntent;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,application=Application.class)
public class WidgetScheduleRegressionTest {
    private Context context;
    @Before public void setup(){context=RuntimeEnvironment.getApplication();context.getSharedPreferences("settings",0).edit().clear().commit();}

    @Test public void refreshTargetsOnlyTheTappedWidget() {
        assertRefreshTarget(AgendaWidget.class, 41);
        assertRefreshTarget(AgendaWidget.class, 42);
        assertRefreshTarget(TwoDayWidget.class, 43);
    }

    private void assertRefreshTarget(Class<? extends AppWidgetProvider> provider, int widgetId) {
        PendingIntent refresh = AgendaWidget.refreshIntent(context, provider, widgetId);
        ShadowPendingIntent pending = Shadows.shadowOf(refresh);
        Intent update = pending.getSavedIntent();
        assertTrue(pending.isBroadcast());
        assertEquals(new ComponentName(context, provider), update.getComponent());
        assertEquals(AppWidgetManager.ACTION_APPWIDGET_UPDATE, update.getAction());
        assertArrayEquals(new int[]{widgetId}, update.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS));
    }

    @Test public void previewsUseTheConfiguredWindowAndBecomeRegularOnTheEventDay() throws Exception {
        Data db=Data.get(context);
        LocalDate today=LocalDate.now(), upcoming=today.plusDays(2);
        JSONObject enabled=Data.make("event","带预览的日程").put("start_at",upcoming.atStartOfDay().toString())
                .put("all_day",true).put(Data.WIDGET_PREVIEW_DAYS,2);
        db.save(enabled);
        db.save(Data.make("event","未开启预览").put("start_at",upcoming.atTime(15,0).toString()));
        db.save(Data.make("event","超出预览天数").put("start_at",upcoming.atTime(16,0).toString())
                .put(Data.WIDGET_PREVIEW_DAYS,1));
        assertEquals(0,db.widgetSchedulePreviews(today.minusDays(1)).length());
        assertEquals(1,db.widgetSchedulePreviews(today).length());
        assertEquals(0,db.widgetSchedulePreviews(upcoming).length());
        assertEquals(3,db.dayTasks(upcoming,false).length());
        assertTrue(DayAgenda.load(context,today).isEmpty());
        assertTrue(DayAgenda.load(context,today.plusDays(1)).isEmpty());
        for(boolean detailed:new boolean[]{false,true}){
            AgendaCollection.Rows rows=new AgendaCollection.Rows(context,detailed);
            rows.onDataSetChanged();
            assertEquals(1,rows.getCount());
            View row=rows.getViewAt(0).apply(context,new FrameLayout(context));
            assertEquals("带预览的日程",((TextView)row.findViewById(R.id.widget_item_title)).getText().toString());
            assertEquals(View.VISIBLE,row.findViewById(R.id.widget_item_preview).getVisibility());
            assertEquals(View.GONE,row.findViewById(R.id.widget_item_done).getVisibility());
            assertEquals(104,((ImageView)row.findViewById(R.id.widget_item_background)).getImageAlpha());
            assertTrue(((TextView)row.findViewById(R.id.widget_item_meta)).getText().toString().endsWith(" 全天"));
        }
    }

    @Test public void recurringPreviewKeepsOccurrenceDatesAndSkipsDeletedOverrides() throws Exception {
        Data db=Data.get(context);
        LocalDate today=LocalDate.now().plusYears(2), first=today.plusDays(1);
        JSONObject series=Data.make("event","带预览的重复日程").put("start_at",first.atTime(10,0).toString())
                .put("recurrence","daily").put(Data.WIDGET_PREVIEW_DAYS,2);
        db.save(series);
        JSONArray rows=db.widgetSchedulePreviews(today);
        assertEquals(2,rows.length());
        assertEquals(first.toString(),rows.getJSONObject(0).getString("occurrence_date"));
        db.save(Recurrences.instance(series,first).put("deleted",true));
        JSONArray remaining=db.widgetSchedulePreviews(today);
        assertEquals(1,remaining.length());
        assertEquals(first.plusDays(1).toString(),remaining.getJSONObject(0).getString("occurrence_date"));
    }

    @Test @Config(sdk=31) public void singleDayRowsClipBothImageAndAnimationAtTheirActualSize(){
        for(int layout:new int[]{R.layout.widget_item,R.layout.widget_item_detailed,R.layout.widget_agenda}){
            View row=new RemoteViews(context.getPackageName(),layout).apply(context,new FrameLayout(context));
            assertTrue(row.getClipToOutline());
            assertNotNull(row.getBackground());
            if(layout!=R.layout.widget_agenda){
                assertNotNull(row.findViewById(R.id.widget_item_background));
                assertNotNull(row.findViewById(R.id.widget_item_animation));
            }
        }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) public void olderAndroidKeepsRoundedBitmapCorners()throws Exception{
        JSONObject record=Data.make("event","旧系统圆角").put("card_background","color").put("card_texture","none");
        android.graphics.Bitmap image=EventColors.widget(context,record,.5f,300,110);
        assertEquals(0,android.graphics.Color.alpha(image.getPixel(0,0)));
        assertEquals(255,android.graphics.Color.alpha(image.getPixel(150,55)));
        image.recycle();
    }

    @Test public void twoDayWidgetKeepsOriginalStyleDespiteGlobalAndRecordOverrides()throws Exception{
        context.getSharedPreferences("settings",0).edit().putString("card_background","motion:gold").putString("card_texture","flow").commit();
        JSONObject record=Data.make("event","双日测试").put("card_background","motion:prism").put("card_texture","glass").put("priority","high");
        TwoDayCollection.Rows factory=new TwoDayCollection.Rows(context,0);
        factory.day=LocalDate.now();factory.rows=Collections.singletonList(record);
        View row=factory.getViewAt(0).apply(context,new FrameLayout(context));
        assertTrue(row instanceof LinearLayout);
        assertNull(row.getBackground());
        assertEquals(0xfff1f0fa,((TextView)row.findViewById(R.id.two_day_item_title)).getCurrentTextColor());
        assertEquals(0xffa8a7bc,((TextView)row.findViewById(R.id.two_day_item_meta)).getCurrentTextColor());
        assertEquals(0xffb6a0ef,((TextView)row.findViewById(R.id.two_day_item_done)).getCurrentTextColor());
        assertNotNull(row.findViewById(R.id.two_day_stripe));
    }

    @Test public void scheduleCsvNeedsDatesWithoutTermAndImportsIdempotently()throws Exception{
        String csv="title,start_at,end_at,location\n阅读,2098-11-23T07:00,2098-11-23T08:00,图书馆\n";
        JSONArray rows=Imports.schedule(csv);
        assertEquals("event",rows.getJSONObject(0).getString("kind"));
        assertEquals("2098-11-23T07:00",rows.getJSONObject(0).getString("start_at"));
        assertEquals(rows.getJSONObject(0).getString("id"),Imports.schedule(csv).getJSONObject(0).getString("id"));
        assertEquals(1,Data.get(context).importNew(rows));
        assertEquals(0,Data.get(context).importNew(Imports.schedule(csv)));
    }

    @Test public void existingCourseRecordsStayInAgendaWithTheirRevisionAndReminder()throws Exception{
        LocalDate date=LocalDate.of(2098,11,24);
        JSONObject old=Data.make("event","旧版课程").put("kind","course").put("start_at",date.atTime(9,0).toString()).put("reminder",true);
        Data.get(context).save(old);String revision=old.getString("revision");
        assertTrue(DayAgenda.load(context,date).stream().anyMatch(row->old.optString("id").equals(row.optString("id"))));
        assertEquals(old.getString("id"),Data.get(context).business("旧版课程","event",0).getJSONObject(0).getString("id"));
        JSONObject stored=Data.get(context).find(old.getString("id"));
        assertEquals(revision,stored.getString("revision"));assertTrue(stored.getBoolean("reminder"));
        assertEquals("event",Data.make("course","兼容旧调用").getString("kind"));
    }

    @Test public void retiredCourseCommandsAreAbsentFromAssistantCatalog()throws Exception{
        for(DayCommands.Entry entry:DayCommands.entries())assertFalse(entry.id.startsWith("course."));
        assertFalse(FeatureGuide.read(context,new JSONObject().put("topic","calendar")).getString("markdown").contains("stage_timetable"));
    }

    @Test public void recurringSchedulesUseNormalWeeklyRules()throws Exception{
        JSONObject event=Data.make("event","重复安排").put("start_at","2098-11-24T09:00").put("recurrence","weekly").put("recurrence_until","2098-12-15");
        Data.validate(event);Data.get(context).save(event);
        assertTrue(DayAgenda.load(context,LocalDate.of(2098,12,1)).stream().anyMatch(row->"重复安排".equals(row.optString("title"))));
    }
}
