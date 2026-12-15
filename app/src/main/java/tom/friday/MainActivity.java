package tom.friday;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MainActivity extends Activity {
    private static final AtomicBoolean hotwordBusy=new AtomicBoolean();
    private EditText key,model,persona,lanPin;
    private Spinner wake,owwWake,wakeEngine,owwFridayCutoff,owwJarvisCutoff,owwPatience;
    private LinearLayout microModelGroup,owwModelGroup,microCutoffGroup,owwCutoffGroup;
    private Spinner voice,wakeSource,liveSource,conversationMode,followupReply,followupContinue,followupMax;
    private CheckBox timed, wakeDiagnostics, rapidWake, listenCue, persistentAudio, webSearch,lanMedia,returnToClock,autostart;
    private Spinner fridayCutoff,nabuCutoff,jarvisCutoff,aec,ns,agc,wakeProfile,wakeChannel,cueVolume;
    private TextView status,google,personaHelp;
    private String pending;
    private final android.os.Handler lanRefreshHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable lanRefresh=()->{if(!isFinishing()&&!isDestroyed()&&status!=null)refresh();};
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        ScrollView scroll=new ScrollView(this);
        LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(16,12,16,12);scroll.addView(l);
        TextView title=new TextView(this);title.setText("Friday · "+BuildConfig.VERSION_NAME+" · Audio persistente");title.setTextSize(24);l.addView(title);
        status=new TextView(this);l.addView(status);
        key=new EditText(this);key.setSingleLine();key.setHint("Chiave API Gemini");key.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);key.setText(FridayPrefs.key(this));l.addView(key);
        model=new EditText(this);model.setSingleLine();model.setHint("Modello Gemini Live");model.setText(FridayPrefs.model(this));l.addView(model);
        wakeEngine=picker(l,"Motore wake",WakeOptions.ENGINE_LABELS,WakeOptions.engineIndex(FridayPrefs.wakeEngine(this)));
        microModelGroup=vertical(l);owwModelGroup=vertical(l);
        wake=picker(microModelGroup,"Wake word",WakeOptions.LABELS,WakeOptions.index(FridayPrefs.microWake(this)));
        owwWake=picker(owwModelGroup,"Wake word",WakeOptions.OWW_LABELS,WakeOptions.owwIndex(FridayPrefs.owwWake(this)));
        TextView voiceLabel=new TextView(this);voiceLabel.setText("Voce Gemini (dalla prossima sessione)");l.addView(voiceLabel);
        voice=new Spinner(this);voice.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,GeminiProtocol.VOICE_LABELS));
        int selectedVoice=GeminiProtocol.voiceIndex(FridayPrefs.voice(this));voice.setSelection(Math.max(0,selectedVoice));l.addView(voice);
        TextView personaLabel=new TextView(this);personaLabel.setText("Prompt personalità (vuoto = default da wake word)");l.addView(personaLabel);
        persona=new EditText(this);persona.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);persona.setMinLines(2);persona.setMaxLines(4);
        persona.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(GeminiProtocol.MAX_PERSONA_CHARS)});
        persona.setText(FridayPrefs.savedPersona(this));l.addView(persona);
        LinearLayout personaRow=new LinearLayout(this);l.addView(personaRow);
        button(personaRow,"Ripristina default",v->{
            persona.setText("");
            FridayPrefs.get(this).edit().remove("custom_persona").apply();
            updatePersonaHelp();
            Toast.makeText(this,"Prompt personalità ripristinato",Toast.LENGTH_SHORT).show();
        });
        personaHelp=new TextView(this);l.addView(personaHelp);
        conversationMode=picker(l,"Conversazione (dalla prossima sessione)",new String[]{"Essenziale","Naturale","Continuativa"},FridayPrefs.conversationMode(this).ordinal());
        followupReply=followupPicker(l,"Attesa dopo domanda",TurnPolicy.REPLY_CHOICES,FridayPrefs.followupReplySec(this),true);
        followupContinue=followupPicker(l,"Attesa follow-up normale",TurnPolicy.CONTINUE_CHOICES,FridayPrefs.followupContinueSec(this),true);
        followupMax=followupPicker(l,"Max follow-up consecutivi",TurnPolicy.MAX_CHOICES,FridayPrefs.followupMax(this),false);
        TextView audioLab=new TextView(this);audioLab.setText("Audio Lab · provider persistente");audioLab.setTextSize(18);l.addView(audioLab);
        wakeProfile=picker(l,"Pipeline wake",WakeCaptureOptions.labels(),FridayPrefs.wakeProfile(this));
        wakeChannel=picker(l,"Canale (solo Native Stereo)",WakeCaptureOptions.channelLabels(),FridayPrefs.wakeChannel(this));
        wakeSource=sourcePicker(l,"Microfono wake word",FridayPrefs.wakeSource(this));
        liveSource=sourcePicker(l,"Microfono Gemini (solo percorso separato)",FridayPrefs.liveSource(this));
        persistentAudio=new CheckBox(this);persistentAudio.setText("Audio persistente (Native): wake e Gemini condividono il microfono");persistentAudio.setChecked(FridayPrefs.persistentAudio(this));l.addView(persistentAudio);
        TextView audioHelp=new TextView(this);audioHelp.setText("Native 48k stereo + source 7 è il riferimento. Persistente usa la sorgente wake anche per Gemini; la sorgente Gemini salvata vale solo nel percorso separato. Mono/Legacy mantengono il percorso precedente. Ferma → scegli → Avvia.");l.addView(audioHelp);
        LinearLayout lab=new LinearLayout(this);l.addView(lab);
        button(lab,"6 / 6",v->{wakeSource.setSelection(AudioSourceOptions.index(6));liveSource.setSelection(AudioSourceOptions.index(6));});
        button(lab,"7 / 7",v->{wakeSource.setSelection(AudioSourceOptions.index(7));liveSource.setSelection(AudioSourceOptions.index(7));});
        button(lab,"7 / 6",v->{wakeSource.setSelection(AudioSourceOptions.index(7));liveSource.setSelection(AudioSourceOptions.index(6));});
        button(lab,"6 / 7",v->{wakeSource.setSelection(AudioSourceOptions.index(6));liveSource.setSelection(AudioSourceOptions.index(7));});
        wakeDiagnostics=new CheckBox(this);wakeDiagnostics.setText("Diagnostica wake continua (1 s)");wakeDiagnostics.setChecked(FridayPrefs.wakeDiagnostics(this));l.addView(wakeDiagnostics);
        rapidWake=new CheckBox(this);rapidWake.setText("Riarmo rapido microWakeWord (solo Realtime/Native)");rapidWake.setChecked(FridayPrefs.rapidWake(this));l.addView(rapidWake);
        listenCue=new CheckBox(this);listenCue.setText("Segnale acustico di ascolto iniziale Gemini");listenCue.setChecked(FridayPrefs.listenCue(this));l.addView(listenCue);
        String[] cueVolumes=new String[100];
        for(int i=0;i<cueVolumes.length;i++)cueVolumes[i]=(i+1)+"%";
        cueVolume=picker(l,"Volume segnale acustico",cueVolumes,FridayPrefs.listenCueVolume(this)-1);
        microCutoffGroup=vertical(l);owwCutoffGroup=vertical(l);
        fridayCutoff=cutoffPicker(microCutoffGroup,"Soglia Hey Friday (MWW)",FridayPrefs.wakeCutoff(this,"friday"));
        nabuCutoff=cutoffPicker(microCutoffGroup,"Soglia Okay Nabu (MWW)",FridayPrefs.wakeCutoff(this,"nabu"));
        jarvisCutoff=cutoffPicker(microCutoffGroup,"Soglia Hey Jarvis (MWW)",FridayPrefs.wakeCutoff(this,"jarvis"));
        owwFridayCutoff=cutoffPicker(owwCutoffGroup,"Soglia openWakeWord · Hey Friday (default 50%)",FridayPrefs.owwCutoff(this,"friday"));
        owwJarvisCutoff=cutoffPicker(owwCutoffGroup,"Soglia openWakeWord · Hey Jarvis (default 50%)",FridayPrefs.owwCutoff(this,"jarvis"));
        owwPatience=picker(owwCutoffGroup,"Pazienza anti-TV (openWakeWord)",new String[]{"1 frame (80 ms · reattivo)","2 frame (160 ms · consigliato)","3 frame (240 ms · anti-TV forte)"},FridayPrefs.owwPatience(this)-1);
        AdapterView.OnItemSelectedListener wakeChanged=new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> parent,View view,int position,long id){updateWakeVisibility();updatePersonaHelp();}
            public void onNothingSelected(AdapterView<?> parent){updateWakeVisibility();updatePersonaHelp();}
        };
        wakeEngine.setOnItemSelectedListener(wakeChanged);
        wake.setOnItemSelectedListener(wakeChanged);
        owwWake.setOnItemSelectedListener(wakeChanged);
        updateWakeVisibility();
        updatePersonaHelp();
        aec=effectPicker(l,"AEC wake",FridayPrefs.wakeEffect(this,"aec"));
        ns=effectPicker(l,"NS wake",FridayPrefs.wakeEffect(this,"ns"));
        agc=effectPicker(l,"AGC wake",FridayPrefs.wakeEffect(this,"agc"));
        TextView effectHelp=new TextView(this);effectHelp.setText("Automatico = nessuna modifica. ON/OFF sperimentale sul recorder wake, condiviso con Gemini in modalità persistente. Ferma prima di cambiare. Soglia bassa può causare false attivazioni.");l.addView(effectHelp);
        webSearch=new CheckBox(this);webSearch.setText("Ricerca Google Web (sperimentale; richiede supporto modello/piano)");webSearch.setChecked(FridayPrefs.webSearch(this));l.addView(webSearch);
        timed=new CheckBox(this);timed.setText("Sveglie e timer sperimentali (possibili crash UI Google)");timed.setChecked(FridayPrefs.timed(this));l.addView(timed);
        lanMedia=new CheckBox(this);lanMedia.setText("Ricevitore DLNA e pannello Web LAN (porta 8200)");lanMedia.setChecked(FridayPrefs.lanMediaEnabled(this));l.addView(lanMedia);
        lanPin=new EditText(this);lanPin.setSingleLine();lanPin.setHint("PIN pannello Web LAN");
        lanPin.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        lanPin.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(12)});
        lanPin.setText(FridayPrefs.lanMediaPin(this));l.addView(lanPin);
        returnToClock=new CheckBox(this);returnToClock.setText("Torna sempre all'Orologio Google a fine riproduzione");
        returnToClock.setChecked(FridayPrefs.returnToClockOnIdle(this));l.addView(returnToClock);
        autostart=new CheckBox(this);autostart.setText("Avvia automaticamente all'accensione");
        autostart.setChecked(FridayPrefs.autostartOnBoot(this));l.addView(autostart);
        TextView lanHelp=new TextView(this);lanHelp.setText("Solo rete fidata: DLNA non autenticato, pannello HTTP con PIN non cifrato. Cambia il PIN predefinito. Avvia salva le impostazioni.");l.addView(lanHelp);
        LinearLayout row=new LinearLayout(this);l.addView(row);
        button(row,"Avvia",v->start("start"));button(row,"Parla ora",v->start("talk"));button(row,"Ferma",v->{FridayPrefs.setServiceArmed(this,false);stopService(new Intent(this,FridayVoiceService.class));status.setText("Arresto richiesto");});
        button(row,"Apri player",v->{
            if(RadioPlayer.INSTANCE.active())startActivity(new Intent(this,PlayerActivity.class));
            else Toast.makeText(this,"Nessun media attivo",Toast.LENGTH_SHORT).show();
        });
        LinearLayout overlayRow=new LinearLayout(this);l.addView(overlayRow);
        button(overlayRow,"Consenti apertura automatica player",v->{
            if(android.provider.Settings.canDrawOverlays(this)){Toast.makeText(this,"Permesso già concesso",Toast.LENGTH_SHORT).show();return;}
            try{startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,android.net.Uri.parse("package:"+getPackageName())));}
            catch(RuntimeException ignored){}
        });
        LinearLayout trialRow=new LinearLayout(this);l.addView(trialRow);
        button(trialRow,"Prova wake locale",v->{
            if (FridayVoiceService.running) { status.setText("Premi Ferma, poi Prova wake locale."); return; }
            FridayPrefs.get(this).edit().putInt("wake_source",AudioSourceOptions.at(wakeSource.getSelectedItemPosition())).apply();
            saveWakeOptions();
            requestMic("trial");
        });
        TextView trialHelp=new TextView(this);
        trialHelp.setText("Prova locale: apri Orologio Google entro 10 s. Dopo 5 s di silenzio, pronuncia la frase una volta ogni 5 s per cinque volte. Aggiorna stato per il risultato.");
        l.addView(trialHelp);
        LinearLayout other=new LinearLayout(this);l.addView(other);
        button(other,"Orologio Google",v->home());button(other,"Aggiorna stato",v->refresh());
        google=new TextView(this);google.setText("Ok Google: stato da leggere");l.addView(google);
        LinearLayout control=new LinearLayout(this);l.addView(control);
        button(control,"Leggi",v->hotword(null,false));
        button(control,"Disattiva",v->new AlertDialog.Builder(this).setTitle("Disattivare Ok Google?").setMessage("Prova il controllo della sola hotword originale. Non disattiva MediaShell. Potrebbe non liberare il microfono. Per tornare allo stato iniziale premi Ripristina.").setNegativeButton("Annulla",null).setPositiveButton("Disattiva",(d,w)->hotword(false,false)).show());
        button(control,"Riattiva",v->hotword(true,false));
        button(control,"Ripristina",v->hotword(null,true));
        TextView help=new TextView(this);help.setText("Avvia salva e attiva Friday senza cambiare schermata. Parla ora avvia senza wake word. Orologio Google apre il quadrante originale. Ok Google cambia solo su richiesta; Ferma non ripristina la hotword. Non usare il bridge sperimentale come unica sveglia.");l.addView(help);
        setContentView(scroll);refresh();
    }
    private LinearLayout vertical(LinearLayout parent){
        LinearLayout group=new LinearLayout(this);group.setOrientation(LinearLayout.VERTICAL);parent.addView(group);return group;
    }
    private void updateWakeVisibility(){
        boolean oww=WakeOptions.ENGINE_OWW.equals(WakeOptions.engineId(wakeEngine.getSelectedItemPosition()));
        microModelGroup.setVisibility(oww?View.GONE:View.VISIBLE);microCutoffGroup.setVisibility(oww?View.GONE:View.VISIBLE);
        owwModelGroup.setVisibility(oww?View.VISIBLE:View.GONE);owwCutoffGroup.setVisibility(oww?View.VISIBLE:View.GONE);
        rapidWake.setVisibility(oww?View.GONE:View.VISIBLE);
    }
    private String selectedWakeModel(){
        boolean oww=WakeOptions.ENGINE_OWW.equals(WakeOptions.engineId(wakeEngine.getSelectedItemPosition()));
        return oww?WakeOptions.owwId(owwWake.getSelectedItemPosition()):WakeOptions.id(wake.getSelectedItemPosition());
    }
    private void updatePersonaHelp(){
        if(persona==null||personaHelp==null)return;
        String wakeModel=selectedWakeModel();
        persona.setHint("Default automatico: "+GeminiProtocol.defaultPersona(wakeModel));
        boolean fileActive=!FridayPrefs.readPersonaFile(this).isEmpty();
        personaHelp.setText((fileActive?"File attivo (sovrascrive UI): ":"Override opzionale da file: ")+FridayPrefs.personaFilePath(this)+" · Le regole dei comandi/tool restano sempre protette.");
    }
    private Spinner followupPicker(LinearLayout layout,String name,int[] choices,int value,boolean seconds){
        String[] labels=new String[choices.length];int index=0;
        labels[0]=seconds?"Predefinita (da profilo)":"Predefinito (da profilo)";
        for(int i=1;i<choices.length;i++){
            int choice=choices[i];labels[i]=seconds?(choice==0?"0 s (spento)":choice+" s"):Integer.toString(choice);
            if(choice==value)index=i;
        }
        return picker(layout,name,labels,index);
    }
    private static int followupValue(Spinner s,int[] choices){
        int i=s.getSelectedItemPosition();
        return i>=0&&i<choices.length?choices[i]:-1;
    }
    private Spinner cutoffPicker(LinearLayout layout,String name,int value){
        String[] labels=new String[91];labels[0]="Predefinita modello";
        for(int i=1;i<labels.length;i++)labels[i]=(i+9)+"%";
        return picker(layout,name,labels,value==0?0:value-9);
    }
    private Spinner effectPicker(LinearLayout layout,String name,int value){
        return picker(layout,name,new String[]{"Automatico (stock)","OFF (prova)","ON (prova)"},value);
    }
    private Spinner picker(LinearLayout layout,String name,String[] labels,int index){
        TextView caption=new TextView(this);caption.setText(name);layout.addView(caption);
        Spinner s=new Spinner(this);s.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,labels));s.setSelection(index);layout.addView(s);return s;
    }
    private int cutoffValue(Spinner s){int i=s.getSelectedItemPosition();return i<=0?0:i+9;}
    private void saveWakeOptions(){
        FridayPrefs.get(this).edit().putString("wake_engine",WakeOptions.engineId(wakeEngine.getSelectedItemPosition()))
            .putString("wake",WakeOptions.id(wake.getSelectedItemPosition())).putString("oww_wake",WakeOptions.owwId(owwWake.getSelectedItemPosition()))
            .putInt("oww_cutoff_friday",cutoffValue(owwFridayCutoff)).putInt("oww_cutoff_jarvis",cutoffValue(owwJarvisCutoff))
            .putInt("oww_patience",WakeOptions.owwPatience(owwPatience.getSelectedItemPosition()+1))
            .putInt("wake_profile",wakeProfile.getSelectedItemPosition()).putInt("wake_channel",wakeChannel.getSelectedItemPosition()).putBoolean("wake_diagnostics",wakeDiagnostics.isChecked())
            .putInt("cutoff_friday",cutoffValue(fridayCutoff)).putInt("cutoff_nabu",cutoffValue(nabuCutoff)).putInt("cutoff_jarvis",cutoffValue(jarvisCutoff))
            .putBoolean("wake_rapid",rapidWake.isChecked()).putBoolean("listen_cue",listenCue.isChecked()).putInt("listen_cue_volume",WakeOptions.cueVolume(cueVolume.getSelectedItemPosition()+1)).putBoolean("persistent_audio",persistentAudio.isChecked())
            .putInt("wake_effect_aec",aec.getSelectedItemPosition()).putInt("wake_effect_ns",ns.getSelectedItemPosition())
            .putInt("wake_effect_agc",agc.getSelectedItemPosition()).apply();
    }
    private Spinner sourcePicker(LinearLayout layout,String label,int source){
        TextView caption=new TextView(this);caption.setText(label);layout.addView(caption);
        Spinner picker=new Spinner(this);picker.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,AudioSourceOptions.labels()));picker.setSelection(AudioSourceOptions.index(source));layout.addView(picker);return picker;
    }
    private void button(LinearLayout row,String name,View.OnClickListener action){Button b=new Button(this);b.setText(name);b.setAllCaps(false);b.setOnClickListener(action);row.addView(b,new LinearLayout.LayoutParams(0,-2,1));}
    @Override protected void onResume(){super.onResume();RadioPlayer.INSTANCE.mainVisible(true);if(status!=null)refresh();}
    @Override protected void onPause(){lanRefreshHandler.removeCallbacks(lanRefresh);RadioPlayer.INSTANCE.mainVisible(false);super.onPause();}
    @Override protected void onDestroy(){lanRefreshHandler.removeCallbacks(lanRefresh);super.onDestroy();}
    private void refresh(){updatePersonaHelp();status.setText((FridayVoiceService.running?FridayVoiceService.status:"Assistente fermo")+"\nWake salvato: "+FridayPrefs.wakeLabel(this)+"\nPrompt personalità: "+FridayPrefs.personaSource(this)+"\nPipeline: "+WakeCaptureOptions.name(FridayPrefs.wakeProfile(this))+" · "+WakeCaptureOptions.channelName(FridayPrefs.wakeChannel(this))+"\nAudio persistente: "+(FridayPrefs.persistentAudio(this)&&FridayPrefs.wakeProfile(this)==WakeCaptureOptions.NATIVE?"ON (sorgente wake condivisa)":"OFF (sorgenti separate)")+"\nSorgenti salvate: wake "+FridayPrefs.wakeSource(this)+" / Gemini legacy "+FridayPrefs.liveSource(this)+"\n"+FridayPrefs.get(this).getString("trial_result","")+"\nLAN media: "+FridayVoiceService.lanStatus());}
    private void hotword(Boolean desired,boolean restore){
        if(!hotwordBusy.compareAndSet(false,true)){google.setText("Ok Google: operazione in corso");return;}
        google.setText("Ok Google: verifica in corso…");
        ContextHolder holder=new ContextHolder(getApplicationContext());
        new Thread(()->{
            String result;
            try{result=restore?HotwordControl.restore(holder.context):HotwordControl.execute(holder.context,desired);}
            catch(Exception e){result="Ok Google: esito non verificato · "+e.getClass().getSimpleName();}
            finally{hotwordBusy.set(false);}
            android.util.Log.i("Friday","hotword "+result);
            final String value=result;runOnUiThread(()->{if(!isFinishing()&&!isDestroyed())google.setText(value);});
        },"friday-hotword").start();
    }
    private static final class ContextHolder {
        final android.content.Context context;
        ContextHolder(android.content.Context context){this.context=context;}
    }
    private void home(){
        if(!YouTubeLauncher.openGoogleClock(this))status.setText("Orologio Google non disponibile");
    }
    private void start(String action){
        String k=key.getText().toString().trim(),m=model.getText().toString().trim();
        if(k.isEmpty()||!GeminiProtocol.validModel(m)){status.setText("Inserisci chiave API e modello Live valido.");return;}
        if(timed.isChecked()&&!FridayPrefs.timed(this)){
            new AlertDialog.Builder(this).setTitle("Bridge sperimentale").setMessage("Sveglie e timer usano un callback non ancora validato. Il launcher Google ha avuto crash durante i test. Abilita solo per prove, non per sveglie importanti.").setNegativeButton("Annulla",null).setPositiveButton("Abilita",(d,w)->saveAndStart(action)).show();
        }else saveAndStart(action);
    }
    private void saveAndStart(String action){
        FridayPrefs.get(this).edit().putString("key",key.getText().toString().trim()).putString("model",model.getText().toString().trim()).putString("voice",GeminiProtocol.VOICES[voice.getSelectedItemPosition()]).putString("custom_persona",GeminiProtocol.sanitizePersona(persona.getText().toString())).putString("conversation_mode",conversationMode.getSelectedItemPosition()==0?"essential":conversationMode.getSelectedItemPosition()==2?"continuous":"natural")
            .putInt("followup_reply_sec",followupValue(followupReply,TurnPolicy.REPLY_CHOICES))
            .putInt("followup_continue_sec",followupValue(followupContinue,TurnPolicy.CONTINUE_CHOICES))
            .putInt("followup_max",followupValue(followupMax,TurnPolicy.MAX_CHOICES)).putBoolean("timed",timed.isChecked()).putBoolean("web_search",webSearch.isChecked()).putBoolean("lan_media_enabled",lanMedia.isChecked()).putBoolean("return_to_clock_on_idle",returnToClock.isChecked()).putBoolean("autostart_on_boot",autostart.isChecked())
            .putString("lan_media_pin",LanMediaServer.sanitizePin(lanPin.getText().toString())).putInt("wake_source",AudioSourceOptions.at(wakeSource.getSelectedItemPosition())).putInt("live_source",AudioSourceOptions.at(liveSource.getSelectedItemPosition())).apply();
        saveWakeOptions();
        requestMic(action);
    }
    private void requestMic(String action){
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){pending=action;requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},1);return;}
        dispatch(action);
    }
    private void dispatch(String action){
        startForegroundService(new Intent(this,FridayVoiceService.class).setAction(action));status.setText("Avvio richiesto");
        lanRefreshHandler.removeCallbacks(lanRefresh);
        if(FridayPrefs.lanMediaEnabled(this)){
            lanRefreshHandler.postDelayed(lanRefresh,400);lanRefreshHandler.postDelayed(lanRefresh,1200);
        }
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){super.onRequestPermissionsResult(request,permissions,grants);if(request==1&&grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED&&pending!=null){String a=pending;pending=null;dispatch(a);}else status.setText("Permesso microfono necessario");}
}
