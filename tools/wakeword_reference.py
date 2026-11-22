# Reference of the streaming pipeline exactly as it will be written in Kotlin.
import sys, wave, numpy as np
from ai_edge_litert.interpreter import Interpreter
M = sys.argv[1]; CLF = sys.argv[2]
mel = Interpreter(model_path=M+"/melspectrogram.tflite"); mel.resize_tensor_input(0,[1,1760],strict=False); mel.allocate_tensors()
emb = Interpreter(model_path=M+"/embedding_model.tflite"); emb.allocate_tensors()
clf = Interpreter(model_path=CLF); clf.allocate_tensors()
def run(it, x):
    it.set_tensor(it.get_input_details()[0]["index"], x); it.invoke()
    return it.get_tensor(it.get_output_details()[0]["index"])
def stream(samples):
    raw = np.zeros(480, np.int16)              # previous 480 samples (silence at start)
    mels = np.ones((76,32), np.float32)        # openWakeWord starts the mel buffer with ones
    embs = []
    scores = []
    for i in range(0, len(samples)-1279, 1280):
        frame = samples[i:i+1280]
        x = np.concatenate([raw, frame]).astype(np.float32)[None,:]   # 1760 raw int16 values as float
        raw = frame[-480:]
        m = run(mel, x).reshape(-1,32)/10 + 2                          # 8 new mel frames
        mels = np.vstack([mels, m])[-76:]
        e = run(emb, mels[None,:,:,None].astype(np.float32)).reshape(96)
        embs.append(e); embs = embs[-16:]
        if len(embs) < 16: scores.append(0.0); continue                # not enough history yet
        scores.append(float(run(clf, np.array(embs,np.float32)[None]).reshape(-1)[0]))
    return np.array(scores)
for p in sys.argv[3:]:
    w = wave.open(p); a = np.frombuffer(w.readframes(w.getnframes()), np.int16)
    # pad 2 s of silence before (history warm-up) and 1 s after
    a = np.concatenate([np.zeros(32000,np.int16), a, np.zeros(16000,np.int16)])
    s = stream(a)
    print(f"{p.split('/')[-1]:12s} max={s.max():.3f} at {s.argmax()*0.08:.2f}s  frames>0.5: {(s>0.5).sum()}")
