package tom.friday;

/** Diagnostics for fixed protocol paths only; never stringify incoming data or exceptions. */
final class FridayLog {
    private FridayLog(){}
    static void soapFailure(String path,Exception error,int code){
        String safe="/avtransport/control".equals(path)||"/rendering/control".equals(path)||"/connection/control".equals(path)?path:"control";
        android.util.Log.w("Friday","soap_failed path="+safe+" exception="+error.getClass().getSimpleName()+" upnp="+code);
    }
    static String rejectionLine(String method,String path,int status,String reason){
        String m="OTHER",p="other",why="invalid";
        if(method!=null)switch(method){
            case "GET":case "POST":case "HEAD":case "SUBSCRIBE":case "UNSUBSCRIBE":m=method;break;
        }
        if(path!=null)switch(path){
            case "/":case "/description.xml":case "/avtransport.xml":case "/rendering.xml":case "/connection.xml":
            case "/avtransport/control":case "/rendering/control":case "/connection/control":
            case "/avtransport/event":case "/rendering/event":case "/connection/event":
            case "/api/status":case "/api/play":case "/api/control":p=path;break;
        }
        if(reason!=null)switch(reason){
            case "bad_line":case "dup_header":case "chunked":case "no_length":case "too_large":
            case "host":case "origin":case "content_type":case "timeout":case "pin":case "not_found":
            case "precondition":case "expect":case "stopped":case "conflict":case "soap":case "invalid":why=reason;break;
        }
        int safeStatus=status>=400&&status<=599?status:400;
        return "http_rejected method="+m+" path="+p+" status="+safeStatus+" reason="+why;
    }
    static void httpRejected(String method,String path,int status,String reason){
        android.util.Log.w("Friday",rejectionLine(method,path,status,reason));
    }
}
