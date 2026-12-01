package com.tdtu.bankingapp.util;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PointF;
import android.graphics.Rect;
import androidx.annotation.NonNull;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceLandmark;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.tensorflow.lite.Interpreter;

/**
 * TensorFlow Lite MobileFaceNet neural face embedding extractor (192-D L2-normalized embedding)
 * combined with 12-D eye-aligned facial geometry into a 204-D hybrid biometric template.
 */
public final class DeepFaceEmbeddingHelper {

    public static final String MODEL_ASSET = "mobilefacenet.tflite";
    public static final int INPUT_SIZE = 112;
    public static final int MIN_GEOMETRIC_SIZE = FaceVectorHelper.MIN_FEATURE_COUNT;
    public static final int EXPECTED_EMBEDDING_DIM = 192;
    public static final int MIN_DEEP_HYBRID_SIZE = MIN_GEOMETRIC_SIZE + EXPECTED_EMBEDDING_DIM;

    private static volatile Interpreter cachedInterpreter;

    private DeepFaceEmbeddingHelper() {
    }

    /**
     * Extracts [12-D canonical geometry] + [192-D L2-normalized MobileFaceNet neural embedding]
     * from an upright bitmap and its detected ML Kit face landmarks.
     */
    @NonNull
    public static List<Double> extractHybridFaceVector(
            @NonNull Context context,
            @NonNull Bitmap uprightBitmap,
            @NonNull Face face
    ) {
        List<Double> geometric = FaceVectorHelper.extractFaceVector(face);
        if (geometric.size() < MIN_GEOMETRIC_SIZE) {
            return Collections.emptyList();
        }
        List<Double> neural = extractNeuralEmbedding(context, uprightBitmap, face);
        if (neural.size() < EXPECTED_EMBEDDING_DIM) {
            return Collections.emptyList();
        }
        List<Double> hybrid = new ArrayList<>(geometric.size() + neural.size());
        hybrid.addAll(geometric);
        hybrid.addAll(neural);
        return hybrid;
    }

    @NonNull
    public static List<Double> extractNeuralEmbedding(
            @NonNull Context context,
            @NonNull Bitmap uprightBitmap,
            @NonNull Face face
    ) {
        Interpreter interpreter = getOrInitInterpreter(context.getApplicationContext());
        if (interpreter == null) {
            return Collections.emptyList();
        }

        Bitmap aligned = alignAndCropFace(uprightBitmap, face);
        try {
            int[] pixels = new int[INPUT_SIZE * INPUT_SIZE];
            aligned.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE);

            ByteBuffer inputBuffer = ByteBuffer.allocateDirect(4 * INPUT_SIZE * INPUT_SIZE * 3);
            inputBuffer.order(ByteOrder.nativeOrder());
            for (int pixel : pixels) {
                float r = (((pixel >> 16) & 0xFF) - 128.0f) / 128.0f;
                float g = (((pixel >> 8) & 0xFF) - 128.0f) / 128.0f;
                float b = ((pixel & 0xFF) - 128.0f) / 128.0f;
                inputBuffer.putFloat(r);
                inputBuffer.putFloat(g);
                inputBuffer.putFloat(b);
            }
            inputBuffer.rewind();

            int[] outShape = interpreter.getOutputTensor(0).shape();
            int embDim = outShape.length >= 2 ? outShape[1] : EXPECTED_EMBEDDING_DIM;
            float[][] output = new float[1][embDim];
            synchronized (interpreter) {
                interpreter.run(inputBuffer, output);
            }

            double sumSq = 0.0;
            for (int i = 0; i < embDim; i++) {
                double val = output[0][i];
                sumSq += val * val;
            }
            double norm = Math.sqrt(sumSq);
            if (norm <= 1e-8) {
                return Collections.emptyList();
            }

            List<Double> normalized = new ArrayList<>(embDim);
            for (int i = 0; i < embDim; i++) {
                normalized.add(output[0][i] / norm);
            }
            return normalized;
        } catch (Exception e) {
            return Collections.emptyList();
        } finally {
            aligned.recycle();
        }
    }

    @NonNull
    private static Bitmap alignAndCropFace(@NonNull Bitmap source, @NonNull Face face) {
        Rect box = face.getBoundingBox();
        float centerX = box.exactCenterX();
        float centerY = box.exactCenterY();
        float side = Math.max(box.width(), box.height()) * 1.15f;
        if (side < 40f) {
            side = Math.min(source.getWidth(), source.getHeight()) * 0.7f;
        }

        double rollDeg = 0.0;
        FaceLandmark leftEyeLm = face.getLandmark(FaceLandmark.LEFT_EYE);
        FaceLandmark rightEyeLm = face.getLandmark(FaceLandmark.RIGHT_EYE);
        if (leftEyeLm != null && rightEyeLm != null) {
            PointF p1 = leftEyeLm.getPosition();
            PointF p2 = rightEyeLm.getPosition();
            PointF screenLeft = p1.x <= p2.x ? p1 : p2;
            PointF screenRight = p1.x <= p2.x ? p2 : p1;
            double dx = screenRight.x - screenLeft.x;
            double dy = screenRight.y - screenLeft.y;
            if (Math.hypot(dx, dy) > 4.0) {
                rollDeg = Math.toDegrees(Math.atan2(dy, dx));
            }
        }

        Matrix matrix = new Matrix();
        matrix.postTranslate(-centerX, -centerY);
        matrix.postRotate((float) -rollDeg);
        float scale = INPUT_SIZE / Math.max(40f, side);
        matrix.postScale(scale, scale);
        matrix.postTranslate(INPUT_SIZE / 2f, INPUT_SIZE / 2f);

        Bitmap target = Bitmap.createBitmap(INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(target);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        canvas.drawBitmap(source, matrix, paint);
        return target;
    }

    private static synchronized Interpreter getOrInitInterpreter(@NonNull Context appContext) {
        if (cachedInterpreter != null) {
            return cachedInterpreter;
        }
        try {
            ByteBuffer modelBuffer = loadModelBuffer(appContext);
            Interpreter.Options opts = new Interpreter.Options();
            opts.setNumThreads(2);
            cachedInterpreter = new Interpreter(modelBuffer, opts);
            return cachedInterpreter;
        } catch (Exception e) {
            return null;
        }
    }

    @NonNull
    private static ByteBuffer loadModelBuffer(@NonNull Context context) throws Exception {
        try (AssetFileDescriptor afd = context.getAssets().openFd(MODEL_ASSET);
             FileInputStream fis = new FileInputStream(afd.getFileDescriptor());
             FileChannel channel = fis.getChannel()) {
            return channel.map(FileChannel.MapMode.READ_ONLY, afd.getStartOffset(), afd.getLength());
        } catch (Exception fallbackIgnored) {
            try (InputStream is = context.getAssets().open(MODEL_ASSET);
                 ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                byte[] chunk = new byte[16384];
                int read;
                while ((read = is.read(chunk)) != -1) {
                    baos.write(chunk, 0, read);
                }
                byte[] bytes = baos.toByteArray();
                ByteBuffer direct = ByteBuffer.allocateDirect(bytes.length);
                direct.order(ByteOrder.nativeOrder());
                direct.put(bytes);
                direct.rewind();
                return direct;
            }
        }
    }
}
