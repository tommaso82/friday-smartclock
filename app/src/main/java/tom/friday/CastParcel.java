package tom.friday;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Bounded Android 10 Bundle decoder. No class loading or Parcelable instantiation. */
final class CastParcel {
    interface Reader {
        int readInt();
        long readLong();
        float readFloat();
        double readDouble();
        byte readByte();
        String readString();
        int position();
        int size();
        void setPosition(int position);
    }
    private static final int MAGIC=0x4C444E42, MAX_BYTES=65536, MAX_COUNT=64, MAX_DEPTH=4;
    private static final class UnsupportedValue extends RuntimeException {}
    private static void require(Reader r,int end,int bytes){
        int pos=r.position();
        if(pos<0||end>r.size()||bytes<0||pos>end||bytes>end-pos)
            throw new IllegalArgumentException("Invalid Cast parcel bounds");
    }
    private static int integer(Reader r,int end){require(r,end,4);return r.readInt();}
    private static String string(Reader r,int end){
        // Parcel strings are UTF-16 with a length, terminating NUL and 4-byte alignment.
        int start=r.position(),length=integer(r,end);
        if(length<-1)throw new IllegalArgumentException("Invalid Cast string");
        if(length>=0){
            long bytes=(2L*(length+1L)+3L)&~3L;
            if(bytes>end-r.position())throw new IllegalArgumentException("Invalid Cast string bounds");
        }
        r.setPosition(start);
        String result=r.readString();
        require(r,end,0);
        if(length>=0&&(result==null||result.length()!=length))throw new IllegalArgumentException("Invalid Cast string");
        return result;
    }
    static Map<String,Object> readBundle(Reader r){return readBundle(r,0,r.size());}
    private static Map<String,Object> readBundle(Reader r,int depth,int limit){
        if(depth>MAX_DEPTH)throw new IllegalArgumentException("Cast bundle nesting");
        int length=integer(r,limit);
        Map<String,Object> result=new LinkedHashMap<>();
        if(length<=0)return result;
        if(length>MAX_BYTES)throw new IllegalArgumentException("Cast bundle size");
        int magic=integer(r,limit),start=r.position();
        if(length>limit-start)throw new IllegalArgumentException("Cast bundle bounds");
        int end=start+length;
        try{
            if(magic!=MAGIC)throw new IllegalArgumentException("Cast bundle magic");
            int count=integer(r,end);
            if(count<0||count>MAX_COUNT)throw new IllegalArgumentException("Cast bundle count");
            for(int i=0;i<count;i++){
                String key=string(r,end);
                if(key==null||result.containsKey(key))throw new IllegalArgumentException("Invalid Cast bundle key");
                try{result.put(key,value(r,end,depth));}
                catch(UnsupportedValue ignored){break;}
            }
            return result;
        }finally{r.setPosition(end);}
    }
    private static Object value(Reader r,int end,int depth){
        switch(integer(r,end)){
            case -1:return null;
            case 0:return string(r,end);
            case 1:return integer(r,end);
            case 3:return readBundle(r,depth+1,end);
            case 4:{
                String cls=string(r,end);
                if(cls==null)return null;
                if(!cls.startsWith("com.google.cast.manager."))throw new UnsupportedValue();
                return readBundle(r,depth+1,end);
            }
            case 5:return integer(r,end);
            case 6:require(r,end,8);return r.readLong();
            case 7:require(r,end,4);return r.readFloat();
            case 8:require(r,end,8);return r.readDouble();
            case 9:return integer(r,end)!=0;
            case 11:{
                int n=integer(r,end);
                if(n<0)return null;
                if(n>MAX_COUNT)throw new UnsupportedValue();
                if(depth>=MAX_DEPTH)throw new IllegalArgumentException("Cast list nesting");
                List<Object> list=new ArrayList<>(n);
                for(int i=0;i<n;i++)list.add(value(r,end,depth+1));
                return list;
            }
            case 20:require(r,end,4);return r.readByte();
            default:throw new UnsupportedValue();
        }
    }
    private static String enumName(Object v,String... names){
        if(!(v instanceof Number))return "UNKNOWN";
        double number=((Number)v).doubleValue();
        return Double.isFinite(number)&&number==Math.rint(number)&&number>=0&&number<names.length
                ?names[(int)number]:"UNKNOWN";
    }
    static String castState(Object v){return enumName(v,"NOT_SET_UP","OFFLINE","READY_TO_CAST","SUSPENDED","UNKNOWN","FORCED_UPDATE");}
    static String playerState(Object v){return enumName(v,"IDLE","PLAYING","BUFFERING","PAUSED","UNKNOWN");}
    static String idleReason(Object v){return enumName(v,"CANCELLED","INTERRUPTED","FINISHED","ERROR","NO_STATUS");}
    static String streamType(Object v){return enumName(v,"NONE","BUFFERED","LIVE");}
    static final int PAUSE=1,SEEK=2,NEXT=64|16,PREVIOUS=128|32;
}
