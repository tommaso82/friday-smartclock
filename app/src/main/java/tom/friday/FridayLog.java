package tom.friday;

/** Diagnostics for fixed protocol paths only; never stringify incoming data or exceptions. */
final class FridayLog {
    private FridayLog(){}
    static void soapFailure(String path,Exception error,int code){
        String safe="/avtransport/control".equals(path)||"/rendering/control".equals(path)||"/connection/control".equals(path)?path:"control";
        android.util.Log.w("Friday","soap_failed path="+safe+" exception="+error.getClass().getSimpleName()+" upnp="+code);
    }
}
