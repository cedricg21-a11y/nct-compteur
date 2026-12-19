package com.k2fsa.sherpa.onnx;

/** Chargement des bibliothèques natives depuis le dossier de la voix NCT (copiées par fr.nct.compteur.Voice). */
public class LibraryLoader {
    private static volatile boolean isLoaded = false;
    public static volatile String dir;

    static synchronized void maybeLoad() {
        if (isLoaded) return;
        if (dir == null) System.loadLibrary("sherpa-onnx-jni");
        else {
            System.load(dir + "/libonnxruntime.so");
            System.load(dir + "/libsherpa-onnx-jni.so");
        }
        isLoaded = true;
    }
}
