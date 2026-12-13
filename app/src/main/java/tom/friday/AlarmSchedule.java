package tom.friday;

import java.io.ByteArrayOutputStream;
import java.time.*;
import java.util.*;

/** Stock alarm schedule. Sunday=0..Saturday=6. No inferred vendor fields. */
final class AlarmSchedule {
    final int hour,minute,second,nano;
    final LocalDate date;
    final SortedSet<Integer> days;
    AlarmSchedule(int hour,int minute,int second,int nano,LocalDate date,Set<Integer> days){
        LocalTime.of(hour,minute,second,nano);
        if((date==null)==(days==null||days.isEmpty()))throw new IllegalArgumentException("schedule oneof");
        TreeSet<Integer> copy=new TreeSet<>();if(days!=null)for(Integer d:days){if(d==null||d<0||d>6||!copy.add(d))throw new IllegalArgumentException("day");}
        this.hour=hour;this.minute=minute;this.second=second;this.nano=nano;this.date=date;this.days=Collections.unmodifiableSortedSet(copy);
    }
    boolean recurring(){return date==null;}
    static AlarmSchedule single(int h,int m,LocalDate d){return new AlarmSchedule(h,m,0,0,d,null);}
    static AlarmSchedule recurring(int h,int m,Set<Integer> days){return new AlarmSchedule(h,m,0,0,null,days);}
    static AlarmSchedule next(int h,int m,LocalDate requested,ZonedDateTime now){
        LocalDate d=requested==null?now.toLocalDate():requested;
        LocalDateTime t=d.atTime(h,m);
        if(requested==null&&!t.isAfter(now.toLocalDateTime()))d=d.plusDays(1);
        AlarmSchedule a=single(h,m,d);a.validateFuture(now);return a;
    }
    void validateFuture(ZonedDateTime now){
        if(recurring())return;
        LocalDateTime t=date.atTime(hour,minute,second,nano);
        List<ZoneOffset> offsets=now.getZone().getRules().getValidOffsets(t);
        if(offsets.size()!=1)throw new IllegalArgumentException("ambiguous or nonexistent local time");
        Instant instant=t.toInstant(offsets.get(0));
        if(!instant.isAfter(now.toInstant())||instant.isAfter(now.plusYears(1).toInstant()))throw new IllegalArgumentException("future date");
    }
    byte[] wire(){
        byte[] time=TimedProtocol.join(TimedProtocol.num(1,hour),TimedProtocol.num(2,minute));
        if(second!=0)time=TimedProtocol.join(time,TimedProtocol.num(3,second));
        if(nano!=0)time=TimedProtocol.join(time,TimedProtocol.num(4,nano));
        if(!recurring())return TimedProtocol.join(TimedProtocol.msg(2,time),TimedProtocol.msg(3,TimedProtocol.join(TimedProtocol.num(1,date.getYear()),TimedProtocol.num(2,date.getMonthValue()),TimedProtocol.num(3,date.getDayOfMonth()))));
        ByteArrayOutputStream packed=new ByteArrayOutputStream();for(int d:days)TimedProtocol.varint(packed,d);
        return TimedProtocol.join(TimedProtocol.msg(2,time),TimedProtocol.msg(4,TimedProtocol.msg(1,packed.toByteArray())));
    }
    static AlarmSchedule decode(List<TimedProtocol.Field> f){
        byte[] t=TimedProtocol.bytes(f,2),d=TimedProtocol.bytes(f,3),r=TimedProtocol.bytes(f,4);
        if(d!=null&&r!=null)throw new IllegalArgumentException("alarm oneof");
        if(t==null||(d==null&&r==null))return null;
        List<TimedProtocol.Field> time=TimedProtocol.parse(t);
        int h=number(time,1,0,23),m=number(time,2,0,59),s=number(time,3,0,59),n=number(time,4,0,999999999);
        if(d!=null){
            List<TimedProtocol.Field> date=TimedProtocol.parse(d);
            try{return new AlarmSchedule(h,m,s,n,LocalDate.of(number(date,1,2000,2199),number(date,2,1,12),number(date,3,1,31)),null);}
            catch(DateTimeException e){throw new IllegalArgumentException("invalid alarm date",e);}
        }
        return new AlarmSchedule(h,m,s,n,null,TimedProtocol.days(r));
    }
    private static int number(List<TimedProtocol.Field> f,int field,int lo,int hi){
        long v=TimedProtocol.scalar(f,field,0);if(v<lo||v>hi)throw new IllegalArgumentException("schedule field");return (int)v;
    }
    boolean same(AlarmSchedule b){return b!=null&&hour==b.hour&&minute==b.minute&&second==b.second&&nano==b.nano&&Objects.equals(date,b.date)&&days.equals(b.days);}
    String description(){return String.format(Locale.ROOT,"%02d:%02d",hour,minute)+(recurring()?" giorni "+days:" "+date);}
}
