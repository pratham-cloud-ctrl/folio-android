-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-dontwarn java.awt.**
-dontwarn javax.imageio.**
# Optional JPEG 2000 decoder is not shipped by PDFBox Android.
-dontwarn com.gemalto.jp2.**
