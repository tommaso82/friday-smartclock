package tom.friday;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import org.tensorflow.lite.DataType;
import org.tensorflow.lite.Interpreter;
import org.tensorflow.lite.Tensor;
import java.io.FileInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

/** Owns three TFLite interpreters only while OWW is selected. */
final class OpenWakeWordEngine implements WakeEngine,OpenWakeWordPipeline.Backend {
    static final int EMBEDDING_THREADS=2,SMALL_MODEL_THREADS=1;
    private MappedByteBuffer melModel,embModel,clsModel;
    private Interpreter melInterpreter,embInterpreter,clsInterpreter;
    private ByteBuffer melIn,melOut,embIn,embOut,clsIn,clsOut;
    private FloatBuffer melInput,melOutput,embInput,embOutput,clsInput,clsOutput;
    private Object[] melArgs,embArgs,clsArgs;
    private Map<Integer,Object> melResults,embResults,clsResults;
    private OpenWakeWordPipeline pipeline;
    private String summary;
    OpenWakeWordEngine(Context context,String selected,float cutoff,int patience)throws Exception{
        try{
            melModel=map(context,"openwakeword/melspectrogram.tflite");
            embModel=map(context,"openwakeword/embedding_model.tflite");
            clsModel=map(context,WakeOptions.owwAsset(selected));
            // 2 threads on the unified 64-node XNNPACK embedding graph; 1 thread on tiny fragmented MEL/classifier graphs.
            melInterpreter=new Interpreter(melModel,options(SMALL_MODEL_THREADS));
            embInterpreter=new Interpreter(embModel,options(EMBEDDING_THREADS));
            clsInterpreter=new Interpreter(clsModel,options(SMALL_MODEL_THREADS));
            melInterpreter.allocateTensors();embInterpreter.allocateTensors();
            if(!Arrays.equals(melInterpreter.getInputTensor(0).shape(),new int[]{1,1760}))
                throw new IllegalArgumentException("OWW mel input shape");
            if(!Arrays.equals(embInterpreter.getInputTensor(0).shape(),new int[]{1,76,32,1}))
                throw new IllegalArgumentException("OWW embedding input shape");
            int[] shape=clsInterpreter.getInputTensor(0).shape();
            if(shape.length!=3||shape[0]!=1||shape[2]!=96||shape[1]<1||shape[1]>64)
                throw new IllegalArgumentException("OWW classifier input shape");
            int frames=shape[1];clsInterpreter.allocateTensors();
            check(melInterpreter.getInputTensor(0),1760,"mel input");
            check(embInterpreter.getInputTensor(0),2432,"embedding input");
            check(clsInterpreter.getInputTensor(0),frames*96,"classifier input");
            melIn=buffer(1760);melOut=buffer(256);embIn=buffer(2432);embOut=buffer(96);clsIn=buffer(frames*96);clsOut=buffer(1);
            melInput=melIn.asFloatBuffer();melOutput=melOut.asFloatBuffer();embInput=embIn.asFloatBuffer();embOutput=embOut.asFloatBuffer();
            clsInput=clsIn.asFloatBuffer();clsOutput=clsOut.asFloatBuffer();
            melArgs=new Object[]{melIn};embArgs=new Object[]{embIn};clsArgs=new Object[]{clsIn};
            melResults=Collections.singletonMap(0,melOut);embResults=Collections.singletonMap(0,embOut);clsResults=Collections.singletonMap(0,clsOut);
            // Static output shapes are known after allocation; no warm-up inference is needed.
            check(melInterpreter.getOutputTensor(0),256,"mel output");
            if(!Arrays.equals(melInterpreter.getOutputTensor(0).shape(),new int[]{1,1,8,32}))
                throw new IllegalArgumentException("OWW mel output shape");
            check(embInterpreter.getOutputTensor(0),96,"embedding output");
            if(!Arrays.equals(embInterpreter.getOutputTensor(0).shape(),new int[]{1,1,1,96}))
                throw new IllegalArgumentException("OWW embedding output shape");
            check(clsInterpreter.getOutputTensor(0),1,"classifier output");
            if(!Arrays.equals(clsInterpreter.getOutputTensor(0).shape(),new int[]{1,1}))
                throw new IllegalArgumentException("OWW classifier output shape");
            summary="engine=openwakeword threshold="+cutoff+" effective_threshold="+cutoff+" patience="+patience+" threads="+EMBEDDING_THREADS+" emb_frames="+frames;
            pipeline=new OpenWakeWordPipeline(this,frames,cutoff,patience);
        }catch(Exception|LinkageError e){close();throw e;}
    }
    private static Interpreter.Options options(int threads){return new Interpreter.Options().setNumThreads(threads).setUseXNNPACK(true);}
    private static MappedByteBuffer map(Context c,String asset)throws Exception{
        // Mapping outlives the descriptors; close both immediately, even if mapping fails.
        try(AssetFileDescriptor afd=c.getAssets().openFd(asset);FileInputStream in=afd.createInputStream();FileChannel channel=in.getChannel()){
            return channel.map(FileChannel.MapMode.READ_ONLY,afd.getStartOffset(),afd.getDeclaredLength());
        }
    }
    private static void check(Tensor tensor,int floats,String label){
        if(tensor.dataType()!=DataType.FLOAT32||tensor.numBytes()!=floats*4)
            throw new IllegalArgumentException("OWW "+label+" tensor");
    }
    private static ByteBuffer buffer(int floats){return ByteBuffer.allocateDirect(floats*4).order(ByteOrder.nativeOrder());}
    private static void fill(FloatBuffer view,float[] values){view.clear();view.put(values);view.rewind();}
    private static void read(FloatBuffer view,float[] values){view.rewind();view.get(values);view.rewind();}
    private static void run(Interpreter interpreter,ByteBuffer in,ByteBuffer out,Object[] args,Map<Integer,Object> results){
        in.rewind();out.rewind();
        // Equivalent to run(in,out), without allocating its Object[] and output map each call.
        interpreter.runForMultipleInputsOutputs(args,results);
    }
    public void runMel(float[] pcm,float[] mel){
        fill(melInput,pcm);run(melInterpreter,melIn,melOut,melArgs,melResults);read(melOutput,mel);
    }
    public void runEmbedding(float[] mel,float[] emb){
        fill(embInput,mel);run(embInterpreter,embIn,embOut,embArgs,embResults);read(embOutput,emb);
    }
    public float runClassifier(float[] emb){
        fill(clsInput,emb);run(clsInterpreter,clsIn,clsOut,clsArgs,clsResults);return clsOutput.get(0);
    }
    public boolean process(short[] frame160,boolean rateValid){return pipeline.process(frame160,rateValid);}
    public float lastScore(){return pipeline.lastScore();}
    public int lastIgnoreWindows(){return pipeline.lastIgnoreWindows();}
    public boolean resetInPlace(){pipeline.reset();return true;}
    public boolean ranInferenceOnLastFrame(){return pipeline.ranInferenceOnLastFrame();}
    public String engineName(){return "openwakeword";}
    public String configSummary(){return summary;}
    public void close(){
        try{if(clsInterpreter!=null)clsInterpreter.close();}
        finally{
            try{if(embInterpreter!=null)embInterpreter.close();}
            finally{
                try{if(melInterpreter!=null)melInterpreter.close();}
                finally{
                    clsInterpreter=embInterpreter=melInterpreter=null;clsModel=embModel=melModel=null;
                    melIn=melOut=embIn=embOut=clsIn=clsOut=null;
                    melInput=melOutput=embInput=embOutput=clsInput=clsOutput=null;
                    melArgs=embArgs=clsArgs=null;melResults=embResults=clsResults=null;pipeline=null;
                }
            }
        }
    }
}
