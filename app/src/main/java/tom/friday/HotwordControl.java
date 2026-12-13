package tom.friday;

import android.content.Context;
import android.os.SystemClock;

/** Vendor interface verified against the stock MediaShell DEX. No callback, root or firmware changes. */
final class HotwordControl {
    static final int GET=5,SET=6;
    static boolean decode(int raw){
        if(raw!=0&&raw!=1)throw new IllegalStateException("Unexpected hotword state");
        return raw==1;
    }
    static boolean read(NativeBinding b)throws Exception{return decode(b.integer(NativeBinding.MEDIA,GET));}
    static String label(boolean enabled){return enabled?"ON":"OFF";}
    /** A null desired value performs only a read. Explicit user action is required for every mutation. */
    static String execute(Context context,Boolean desired)throws Exception{
        try(NativeBinding b=NativeBinding.media(context)){
            boolean before=read(b);
            if(desired==null)return "Ok Google: "+label(before);
            if(before!=desired){
                // Save the initial state before mutating; the setting may outlive this app.
                if(!FridayPrefs.get(context).contains("hotword_original")&&
                    !FridayPrefs.get(context).edit().putBoolean("hotword_original",before).commit())
                    throw new IllegalStateException("Cannot save initial state");
                b.call(NativeBinding.MEDIA,SET,p->p.writeInt(desired?1:0));
            }
            SystemClock.sleep(350);
            boolean actual=read(b);
            if(actual!=desired)return "Ok Google: "+label(actual)+" · richiesta non confermata";
            return "Ok Google: "+label(actual)+" · confermato (prima "+label(before)+")";
        }
    }
    static String restore(Context c)throws Exception{
        if(!FridayPrefs.get(c).contains("hotword_original"))return execute(c,null)+" · nessuna modifica salvata";
        boolean original=FridayPrefs.get(c).getBoolean("hotword_original",true);
        String result=execute(c,original);
        // Keep original state for explicit future restoration, even if vendor reapplies its setting.
        return result+" · ripristino richiesto";
    }
}
