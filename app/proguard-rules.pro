# ONNX Runtime's native code looks these classes up by name, and the library doesn't say so itself
-keep class ai.onnxruntime.** { *; }
