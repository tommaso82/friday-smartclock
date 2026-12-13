package tom.friday;

import org.junit.Test;
import static org.junit.Assert.*;
import java.time.*;
import java.util.*;

public class NativeAlarmScheduleTest {
    private static byte[] id={65,66};
    private static AlarmSchedule once=AlarmSchedule.single(7,30,LocalDate.of(2027,1,2));
    private static List<TimedProtocol.Field> op(byte[] request,int number){
        return TimedProtocol.parse(TimedProtocol.bytes(TimedProtocol.parse(TimedProtocol.bytes(TimedProtocol.parse(request),23)),number));
    }
    private static TimedProtocol.Event event(AlarmSchedule a,long state){
        byte[] raw=TimedProtocol.join(TimedProtocol.msg(1,id),a.wire(),TimedProtocol.num(5,state),TimedProtocol.msg(8,new byte[]{8,1}),new byte[]{(byte)0xa5,0x01,1,2,3,4});
        return TimedProtocol.events(TimedProtocol.msg(1,raw),true).get(0);
    }
    @Test public void recurrencePackedSundayAndSaturday(){
        AlarmSchedule a=AlarmSchedule.recurring(7,30,new TreeSet<>(Arrays.asList(0,1,6)));
        List<TimedProtocol.Field> f=op(TimedProtocol.createRecurring(123,a),5);
        assertArrayEquals(new byte[]{10,3,0,1,6},TimedProtocol.bytes(f,4));
        assertNull(TimedProtocol.bytes(f,3));assertTrue(a.same(AlarmSchedule.decode(f)));
    }
    @Test public void editKeepsIdStateRingtoneAndFixedUnknown(){
        TimedProtocol.Event e=event(once,4);
        AlarmSchedule next=AlarmSchedule.single(8,15,once.date);
        List<TimedProtocol.Field> f=op(TimedProtocol.edit(44,e,next),8);
        assertArrayEquals(id,TimedProtocol.bytes(f,1));
        List<TimedProtocol.Field> updated=TimedProtocol.parse(TimedProtocol.bytes(f,2));
        assertArrayEquals(id,TimedProtocol.bytes(updated,1));assertEquals(4,TimedProtocol.scalar(updated,5,-1));
        assertArrayEquals(new byte[]{8,1},TimedProtocol.bytes(updated,8));
        assertArrayEquals(new byte[]{(byte)0xa5,1,1,2,3,4},TimedProtocol.single(updated,20,5).raw);
        assertTrue(next.same(AlarmSchedule.decode(updated)));
    }
    @Test public void editPreservesNestedUnknownTimeAndReplacesCalendar(){
        List<TimedProtocol.Field> f=TimedProtocol.parse(once.wire());
        byte[] time=TimedProtocol.join(TimedProtocol.bytes(f,2),TimedProtocol.num(10,77));
        byte[] date=TimedProtocol.join(TimedProtocol.bytes(f,3),TimedProtocol.num(10,88));
        byte[] raw=TimedProtocol.join(TimedProtocol.msg(1,id),TimedProtocol.msg(2,time),TimedProtocol.msg(3,date),TimedProtocol.num(5,1));
        TimedProtocol.Event e=TimedProtocol.events(TimedProtocol.msg(1,raw),true).get(0);
        AlarmSchedule next=AlarmSchedule.single(9,10,once.date);
        List<TimedProtocol.Field> edited=TimedProtocol.parse(TimedProtocol.bytes(op(TimedProtocol.edit(4,e,next),8),2));
        assertArrayEquals(TimedProtocol.bytes(TimedProtocol.parse(next.wire()),3),TimedProtocol.bytes(edited,3));
        assertEquals(77,TimedProtocol.scalar(TimedProtocol.parse(TimedProtocol.bytes(edited,2)),10,-1));
        assertTrue(next.same(AlarmSchedule.decode(edited)));
        AlarmSchedule changed=AlarmSchedule.single(9,10,once.date.plusDays(1));
        assertTrue(changed.same(AlarmSchedule.decode(TimedProtocol.parse(TimedProtocol.bytes(op(TimedProtocol.edit(5,e,changed),8),2)))));
    }
    @Test public void toggleAndDeleteUseNativeIdAndFullEvent(){
        TimedProtocol.Event e=event(once,4);
        assertEquals(1,TimedProtocol.scalar(op(TimedProtocol.toggle(1,e,true),6),2,-1));
        byte[] list=TimedProtocol.bytes(op(TimedProtocol.delete(2,e),2),1);
        assertArrayEquals(e.raw,TimedProtocol.bytes(TimedProtocol.parse(list),1));
        assertEquals(e.ref,event(once,1).ref);assertNotEquals(e.ref,TimedProtocol.reference(false,id));
    }
    @Test public void rejectDuplicateAndWrongWire(){
        TimedProtocol.Event e=event(once,1);
        assertThrows(IllegalArgumentException.class,()->TimedProtocol.events(TimedProtocol.join(TimedProtocol.msg(1,e.raw),TimedProtocol.msg(1,e.raw)),true));
        assertThrows(IllegalArgumentException.class,()->TimedProtocol.events(TimedProtocol.num(1,42),true));
        assertThrows(IllegalArgumentException.class,()->TimedProtocol.days(new byte[]{10,2,1,1}));
        assertThrows(IllegalArgumentException.class,()->TimedProtocol.days(new byte[]{10,1,7}));
    }
    @Test public void localTimeRejectsDstGapAndOverlap(){
        ZonedDateTime now=ZonedDateTime.of(2026,1,1,12,0,0,0,ZoneId.of("Europe/Rome"));
        assertThrows(IllegalArgumentException.class,()->AlarmSchedule.next(2,30,LocalDate.of(2026,3,29),now));
        assertThrows(IllegalArgumentException.class,()->AlarmSchedule.next(2,30,LocalDate.of(2026,10,25),now));
        assertEquals(LocalDate.of(2026,1,2),AlarmSchedule.next(7,0,null,now).date);
    }
    @Test public void timerFieldsStayDistinct(){
        byte[] raw=TimedProtocol.join(TimedProtocol.msg(1,id),TimedProtocol.num(2,1),TimedProtocol.num(3,120000),TimedProtocol.num(5,1800000000000L));
        TimedProtocol.Event e=TimedProtocol.events(TimedProtocol.msg(1,raw),false).get(0);
        assertEquals(Long.valueOf(120000),e.durationMs);assertEquals(Long.valueOf(1800000000000L),e.deadlineMs);assertNull(e.alternateTimeMs);
        assertThrows(IllegalArgumentException.class,()->TimedProtocol.events(TimedProtocol.msg(1,TimedProtocol.join(raw,TimedProtocol.num(4,20))),false));
    }
    @Test public void calendarConversionsPreserveOtherFields(){
        AlarmSchedule repeating=AlarmSchedule.recurring(8,15,new TreeSet<>(Arrays.asList(0,2,6)));
        AlarmSchedule changedDays=AlarmSchedule.recurring(8,15,new TreeSet<>(Arrays.asList(1,3,5)));
        AlarmSchedule changedDate=AlarmSchedule.single(9,10,once.date.plusDays(2));
        for(AlarmSchedule[] pair:new AlarmSchedule[][]{{once,repeating},{repeating,changedDate},{repeating,changedDays},{once,changedDate}}){
            List<TimedProtocol.Field> f=TimedProtocol.parse(pair[0].wire());
            byte[] raw=TimedProtocol.join(TimedProtocol.msg(1,id),TimedProtocol.msg(2,TimedProtocol.join(TimedProtocol.bytes(f,2),TimedProtocol.num(10,77))),
                    TimedProtocol.msg(pair[0].recurring()?4:3,TimedProtocol.bytes(f,pair[0].recurring()?4:3)),
                    TimedProtocol.num(5,4),TimedProtocol.num(6,1),TimedProtocol.num(7,1),TimedProtocol.msg(8,new byte[]{8,1}),
                    TimedProtocol.num(9,2),TimedProtocol.num(12,7),new byte[]{(byte)0xa5,1,1,2,3,4});
            TimedProtocol.Event e=TimedProtocol.events(TimedProtocol.msg(1,raw),true).get(0);
            byte[] wire=TimedProtocol.edit(123,e,pair[1]);
            assertEquals(123,TimedProtocol.requestId(TimedProtocol.parse(wire)));
            List<TimedProtocol.Field> envelope=op(wire,8);
            assertArrayEquals(id,TimedProtocol.bytes(envelope,1));
            List<TimedProtocol.Field> updated=TimedProtocol.parse(TimedProtocol.bytes(envelope,2));
            assertTrue(pair[1].same(AlarmSchedule.decode(updated)));
            assertNull(TimedProtocol.bytes(updated,pair[1].recurring()?3:4));
            assertEquals(77,TimedProtocol.scalar(TimedProtocol.parse(TimedProtocol.bytes(updated,2)),10,-1));
            for(TimedProtocol.Field old:TimedProtocol.parse(raw)){
                if(old.n==2||old.n==3||old.n==4)continue;
                assertArrayEquals(old.raw,TimedProtocol.single(updated,old.n,old.w).raw);
            }
        }
    }
    @Test public void skipNextUsesOnlyRecurringNativeId(){
        TimedProtocol.Event e=event(AlarmSchedule.recurring(7,30,new TreeSet<>(Arrays.asList(1,3))),1);
        byte[] wire=TimedProtocol.skipNext(321,e);
        assertEquals(321,TimedProtocol.requestId(TimedProtocol.parse(wire)));
        List<TimedProtocol.Field> f=op(wire,9);
        assertEquals(1,f.size());assertArrayEquals(id,TimedProtocol.bytes(f,1));
        assertThrows(IllegalArgumentException.class,()->TimedProtocol.skipNext(321,event(once,1)));
        assertThrows(IllegalArgumentException.class,()->TimedProtocol.skipNext(321,timer(2)));
    }
    private static TimedProtocol.Event timer(int state){
        byte[] raw=TimedProtocol.join(TimedProtocol.msg(1,id),TimedProtocol.num(2,state),TimedProtocol.num(3,120000),
                TimedProtocol.num(state==2?4:5,state==2?45000:1800000000000L));
        return TimedProtocol.events(TimedProtocol.msg(1,raw),false).get(0);
    }
    private static String text(List<TimedProtocol.Field> f,int n){
        return new String(TimedProtocol.bytes(f,n),java.nio.charset.StandardCharsets.UTF_8);
    }
    private static List<TimedProtocol.Field> clientPayload(byte[] wire,long requestId,String action,String key,String type){
        List<TimedProtocol.Field> root=TimedProtocol.parse(wire);
        assertEquals(2,root.size());assertEquals(1,root.get(0).n);assertEquals(4,root.get(1).n);
        assertEquals(2,root.get(0).w);assertEquals(2,root.get(1).w);
        List<TimedProtocol.Field> header=TimedProtocol.parse(TimedProtocol.bytes(root,1));
        assertEquals(1,header.size());assertEquals(requestId,TimedProtocol.scalar(header,1,-1));
        assertNull(TimedProtocol.bytes(root,5));assertNull(TimedProtocol.bytes(root,23));
        List<TimedProtocol.Field> execution=TimedProtocol.parse(TimedProtocol.bytes(root,4));
        assertEquals(1,execution.size());
        List<TimedProtocol.Field> op=TimedProtocol.parse(TimedProtocol.bytes(execution,1));
        assertEquals(2,op.size());assertEquals(action,text(op,1));
        List<TimedProtocol.Field> args=TimedProtocol.parse(TimedProtocol.bytes(op,2));
        assertEquals(1,args.size());
        List<TimedProtocol.Field> entry=TimedProtocol.parse(TimedProtocol.bytes(args,1));
        assertEquals(2,entry.size());assertEquals(key,text(entry,1));
        List<TimedProtocol.Field> protobuf=TimedProtocol.parse(TimedProtocol.bytes(entry,2));
        assertEquals(2,protobuf.size());assertEquals(type,text(protobuf,1));
        return TimedProtocol.parse(TimedProtocol.bytes(protobuf,2));
    }
    @Test public void createTimerD4WireRoundTrip(){
        long deadline=1800000120000L;
        byte[] wire=TimedProtocol.createTimer(11,"friday-test",120000,deadline,"Tè\n caldo\u0001");
        List<TimedProtocol.Field> params=clientPayload(wire,11,"timer.CREATE_TIMER","timer_params","assistant.api.params.TimerParams");
        assertEquals(1,params.size());
        List<TimedProtocol.Field> fields=TimedProtocol.parse(TimedProtocol.bytes(params,1));
        assertEquals(5,fields.size());assertEquals("friday-test",text(fields,1));assertEquals(1,TimedProtocol.scalar(fields,2,-1));
        assertEquals(120000,TimedProtocol.scalar(fields,3,-1));assertEquals(deadline,TimedProtocol.scalar(fields,5,-1));
        assertEquals("Tè  caldo",text(fields,6));assertNull(TimedProtocol.single(fields,4,0));
        assertEquals(60,TimedProtocol.cleanLabel(String.join("",Collections.nCopies(100,"x"))).length());
        for(long bad:new long[]{0,999,1001,86401000})assertThrows(IllegalArgumentException.class,()->TimedProtocol.createTimer(11,"test",bad,deadline,""));
        assertThrows(IllegalArgumentException.class,()->TimedProtocol.createTimer(11,"",1000,deadline,""));
        assertThrows(IllegalArgumentException.class,()->TimedProtocol.createTimer(11,String.join("",Collections.nCopies(65,"è")),1000,deadline,""));
        assertThrows(IllegalArgumentException.class,()->TimedProtocol.createTimer(11,"test",1000,0,""));
        List<TimedProtocol.Field> withoutLabel=clientPayload(TimedProtocol.createTimer(12,"test",86400000,deadline,null),12,"timer.CREATE_TIMER","timer_params","assistant.api.params.TimerParams");
        assertNull(TimedProtocol.bytes(TimedProtocol.parse(TimedProtocol.bytes(withoutLabel,1)),6));
    }
    @Test public void addAndResetTimerD4WireRoundTrip(){
        TimedProtocol.Event e=timer(2);
        List<TimedProtocol.Field> add=clientPayload(TimedProtocol.addTimeToTimer(22,e,30),22,"timer.ADD_TIME_TO_TIMER","timer_add_time_to_timer_args","assistant.api.client_op.TimerAddTimeToTimerArgs");
        assertEquals(2,add.size());assertArrayEquals(id,TimedProtocol.bytes(add,1));assertEquals(30,TimedProtocol.scalar(add,2,-1));
        List<TimedProtocol.Field> reset=clientPayload(TimedProtocol.resetTimer(23,e),23,"timer.RESET_TIMER","timer_reset_timer_args","assistant.api.client_op.TimerResetTimerArgs");
        assertEquals(1,reset.size());assertArrayEquals(id,TimedProtocol.bytes(reset,1));
        assertThrows(IllegalArgumentException.class,()->TimedProtocol.addTimeToTimer(22,e,0));
        assertThrows(IllegalArgumentException.class,()->TimedProtocol.addTimeToTimer(22,e,86401));
        assertThrows(IllegalArgumentException.class,()->TimedProtocol.addTimeToTimer(22,event(once,1),30));
        assertThrows(IllegalArgumentException.class,()->TimedProtocol.resetTimer(23,event(once,1)));
    }
    @Test public void pausedTimerFieldFourRemainsDistinct(){
        TimedProtocol.Event e=timer(2);
        assertEquals(2,e.state);assertEquals(Long.valueOf(120000),e.durationMs);
        assertEquals(Long.valueOf(45000),e.alternateTimeMs);assertNull(e.deadlineMs);
        byte[] zero=TimedProtocol.join(TimedProtocol.msg(1,id),TimedProtocol.num(2,2),TimedProtocol.num(3,120000),TimedProtocol.num(4,0));
        assertEquals(Long.valueOf(0),TimedProtocol.events(TimedProtocol.msg(1,zero),false).get(0).alternateTimeMs);
    }
    private static TimedProtocol.Event timerSnapshot(int state,long duration,long time){
        byte[] raw=TimedProtocol.join(TimedProtocol.msg(1,id),TimedProtocol.num(2,state),TimedProtocol.num(3,duration),
                TimedProtocol.num(state==2?4:5,time));
        return TimedProtocol.events(TimedProtocol.msg(1,raw),false).get(0);
    }
    @Test public void verificationRequiresObservedTimerChanges(){
        long now=1800000000000L;
        TimedProtocol.Event running=timerSnapshot(1,120000,now+120000);
        TimedProtocol.Event paused=timerSnapshot(2,120000,45000);
        assertFalse(TimedProtocol.timerAddVerified(running,running,1000));
        assertFalse(TimedProtocol.timerAddVerified(paused,paused,1000));
        assertTrue(TimedProtocol.timerAddVerified(running,timerSnapshot(1,121000,now+121000),1000));
        assertTrue(TimedProtocol.timerAddVerified(paused,timerSnapshot(2,120000,46000),1000));
        assertFalse(TimedProtocol.timerAddVerified(paused,timerSnapshot(2,120000,44000),1000));
        assertFalse(TimedProtocol.timerAddVerified(paused,running,1000));
        assertFalse(TimedProtocol.timerResetVerified(running,running,now));
        assertTrue(TimedProtocol.timerResetVerified(paused,running,now));
        assertTrue(TimedProtocol.timerResetVerified(timerSnapshot(1,120000,now+45000),running,now));
        assertFalse(TimedProtocol.timerResetVerified(paused,timerSnapshot(1,120000,now+45000),now));
    }
    @Test public void readbackStopsImmediatelyOnTerminalResult()throws Exception{
        java.util.List<Long> pauses=new java.util.ArrayList<>();
        int[] reads={0};
        String result=TimedBridgeService.pollReadOnly(()->{reads[0]++;return "verified";},pauses::add);
        assertEquals("verified",result);assertEquals(1,reads[0]);assertTrue(pauses.isEmpty());
        result=TimedBridgeService.pollReadOnly(()->{reads[0]++;return "ambiguous";},pauses::add);
        assertEquals("ambiguous",result);assertEquals(2,reads[0]);assertTrue(pauses.isEmpty());
    }
    @Test public void readbackWaitsOnlyForPendingSnapshots()throws Exception{
        java.util.List<Long> pauses=new java.util.ArrayList<>();int[] reads={0};
        String result=TimedBridgeService.pollReadOnly(()->++reads[0]==3?"verified":null,pauses::add);
        assertEquals("verified",result);assertEquals(3,reads[0]);
        assertEquals(java.util.Arrays.asList(120L,250L),pauses);
        pauses.clear();reads[0]=0;
        assertNull(TimedBridgeService.pollReadOnly(()->{reads[0]++;return null;},pauses::add));
        assertEquals(3,reads[0]);assertEquals(java.util.Arrays.asList(120L,250L),pauses);
    }
}
