package tom.friday;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;

/** Live API message framing, independent of Android audio. No credentials in protocol messages. */
final class GeminiProtocol {
    static final String DEFAULT_MODEL="gemini-3.1-flash-live-preview";
    static final String DEFAULT_VOICE="Kore";
    static final String[] VOICES={"Kore","Gacrux","Sulafat","Aoede","Leda"};
    static boolean validVoice(String voice){for(String v:VOICES)if(v.equals(voice))return true;return false;}
    static boolean validModel(String model){return model!=null&&model.matches("(models/)?gemini-[A-Za-z0-9._-]*live[A-Za-z0-9._-]*");}
    static JSONObject setup(String model) throws JSONException {return setup(model,false);}
    static JSONObject setup(String model,boolean timed) throws JSONException {return setup(model,timed,DEFAULT_VOICE);}
    static JSONObject setup(String model,boolean timed,String voice) throws JSONException {return setup(model,timed,voice,false,false);}
    static JSONObject setup(String model,boolean timed,String voice,boolean manualVad) throws JSONException {return setup(model,timed,voice,manualVad,false);}
    static JSONObject setup(String model,boolean timed,String voice,boolean manualVad,boolean webSearch) throws JSONException {
        if(!validVoice(voice))throw new IllegalArgumentException("Invalid voice");
        if(!validModel(model))throw new IllegalArgumentException("Invalid Live model");
        String name=model.startsWith("models/")?model:"models/"+model;
        JSONObject gen=new JSONObject().put("responseModalities",new JSONArray().put("AUDIO"))
                .put("speechConfig",new JSONObject().put("voiceConfig",new JSONObject().put("prebuiltVoiceConfig",new JSONObject().put("voiceName",voice))));
        JSONObject instruction=new JSONObject().put("parts",new JSONArray().put(new JSONObject().put("text",
                "Sei Friday, un assistente vocale. Mantieni una personalità calma, precisa, professionale e leggermente ironica quando appropriato. Rispondi in italiano naturale, breve e utile. Usa esclusivamente gli strumenti dichiarati per controllare la Lenovo. Non inventare esiti: conferma solo risultati verificati, spiega esiti incerti e funzioni non disponibili. Chiedi chiarimenti per orari, riferimenti o richieste ambigue. Non chiedere mai riferimenti o ID tecnici all'utente. Prima di modificare, disabilitare, riabilitare, saltare, mettere in pausa, riprendere, estendere, resettare o cancellare una sveglia o un timer, chiama sempre autonomamente list_events; se nell'elenco c'è un solo evento compatibile con la richiesta agisci direttamente, chiedi chiarimento solo se esistono più eventi ambigui, e cancella una sveglia solo su richiesta esplicita. Per ricorrenze usa giorni 0 domenica, 1 lunedì fino a 6 sabato. Usa solo i valori letti dagli strumenti per sveglie, timer, volume e luminosità; non inventare esiti o funzioni non dichiarate. Non ripetere una mutazione fallita o incerta. Usa gli identificativi restituiti dall'elenco. Non avviare conversazioni senza richiesta. Quando chiedi un chiarimento o una conferma, formula sempre una domanda esplicita. Se l'utente ringrazia o saluta per chiudere, rispondi brevissimamente senza fare domande. Se durante un follow-up senti rumore, TV o persone che parlano tra loro senza rivolgersi a te, non rispondere. Non aggiungere mai domande di cortesia finali come «Serve altro?», «C'è altro?» o «Posso aiutarti con qualcos'altro?»: fai una domanda solo quando ti manca un dato o una conferma. Se una sveglia o un timer sta suonando (stato 3), per fermarlo o spegnerlo chiama direttamente stop_ringing (o snooze_alarm per posticipare una sveglia), non pause_timer, delete_timer o disable_alarm. Usa get_media_status e control_media solo per leggere o controllare una riproduzione o app Cast già attiva; non esistono comandi nativi per avviare musica o radio da fermo."+
                (webSearch?" Per meteo, notizie, sport e informazioni aggiornate usa la ricerca Google integrata, rispondendo in modo breve e naturale.":""))));
        JSONArray tools=new JSONArray();
        if(webSearch)tools.put(new JSONObject().put("googleSearch",new JSONObject()));
        tools.put(new JSONObject().put("functionDeclarations",DeviceTools.declarations(timed)));
        JSONObject message=new JSONObject().put("setup",new JSONObject().put("model",name).put("generationConfig",gen)
                .put("inputAudioTranscription",new JSONObject()).put("outputAudioTranscription",new JSONObject())
                .put("systemInstruction",instruction).put("tools",tools));
        if(manualVad)message.getJSONObject("setup").put("realtimeInputConfig",new JSONObject()
                .put("automaticActivityDetection",new JSONObject().put("disabled",true))
                .put("activityHandling","NO_INTERRUPTION"));
        return message;
    }
    /** Socket callback: strip transcription payloads before the bounded audio/control queue.
     * Return false for a pure transcription delta. Mixed control/audio messages survive. */
    static boolean retainServerMessage(JSONObject message,TurnPolicy.TranscriptTail transcript){
        JSONObject content=message.optJSONObject("serverContent");
        if(content==null)return true;
        boolean grounding=content.has("groundingMetadata");
        content.remove("groundingMetadata");
        boolean input=content.has("inputTranscription");
        boolean outputPresent=content.has("outputTranscription");
        if(input){
            JSONObject recognized=content.optJSONObject("inputTranscription");
            if(recognized!=null){
                if(!recognized.has("text"))transcript.markInputSpeech();
                else{
                    Object value=recognized.opt("text");
                    if(value instanceof String){
                        String speech=(String)value;
                        for(int i=0;i<speech.length();i++){
                            char c=speech.charAt(i);
                            if(!Character.isWhitespace(c)&&!Character.isSpaceChar(c)){
                                transcript.markInputSpeech();
                                break;
                            }
                        }
                    }
                }
            }
            // Retain only the boolean; never queue or keep input transcription text.
            content.remove("inputTranscription");
        }
        if(outputPresent){
            JSONObject output=content.optJSONObject("outputTranscription");
            Object delta=output==null?null:output.opt("text");
            if(delta instanceof String)transcript.append((String)delta);
            content.remove("outputTranscription");
        }
        if(content.optBoolean("turnComplete")||content.optBoolean("interrupted"))transcript.seal();
        return !(input||outputPresent||grounding)||content.has("modelTurn")||content.has("turnComplete")||
                content.has("generationComplete")||content.has("interrupted")||
                content.has("waitingForInput")||content.has("voiceActivity")||
                message.has("toolCall")||message.has("goAway")||
                message.has("voiceActivity")||message.has("setupComplete");
    }
    static JSONObject activityStart() throws JSONException {
        return new JSONObject().put("realtimeInput",new JSONObject().put("activityStart",new JSONObject()));
    }
    static JSONObject activityEnd() throws JSONException {
        return new JSONObject().put("realtimeInput",new JSONObject().put("activityEnd",new JSONObject()));
    }
    static JSONObject audio(String encoded) throws JSONException {
        return new JSONObject().put("realtimeInput",new JSONObject().put("audio",new JSONObject()
                .put("mimeType","audio/pcm;rate=16000").put("data",encoded)));
    }
    static JSONObject endAudio() throws JSONException {
        return new JSONObject().put("realtimeInput",new JSONObject().put("audioStreamEnd",true));
    }
}
