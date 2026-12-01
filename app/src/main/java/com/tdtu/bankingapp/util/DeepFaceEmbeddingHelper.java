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
     * using eye-anchored alignment and adaptive lighting stabilization.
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
        return combineHybrid(geometric, neural);
    }

    /**
     * Builds a multi-scale averaged 204-D centroid template during eKYC enrollment so later scans
     * tolerate natural distance and slight angle changes instead of requiring an identical frame.
     */
    @NonNull
    public static List<Double> extractEnrollmentHybridVector(
            @NonNull Context context,
            @NonNull Bitmap uprightBitmap,
            @NonNull Face face
    ) {
        List<Double> geometric = FaceVectorHelper.extractFaceVector(face);
        if (geometric.size() < MIN_GEOMETRIC_SIZE) {
            return Collections.emptyList();
        }

        float[] scales = new float[]{0.94f, 1.0f, 1.06f};
        List<List<Double>> scaleEmbeddings = new ArrayList<>(scales.length);
        for (float scale : scales) {
            List<Double> emb = extractNeuralEmbeddingWithConfig(context, uprightBitmap, face, scale, false);
            if (emb.size() >= EXPECTED_EMBEDDING_DIM) {
                scaleEmbeddings.add(emb);
            }
        }
        if (scaleEmbeddings.isEmpty()) {
            return Collections.emptyList();
        }

        List<Double> centroid = averageAndNormalizeEmbeddings(scaleEmbeddings);
        if (centroid.size() < EXPECTED_EMBEDDING_DIM) {
            return Collections.emptyList();
        }
        return combineHybrid(geometric, centroid);
    }

    /**
     * Produces upright + horizontally mirrored 204-D verification candidates so front-camera
     * mirror differences between enrollment capture and live analysis never lock out the owner.
     */
    @NonNull
    public static List<List<Double>> extractVerificationCandidates(
            @NonNull Context context,
            @NonNull Bitmap uprightBitmap,
            @NonNull Face face
    ) {
        List<Double> geometric = FaceVectorHelper.extractFaceVector(face);
        if (geometric.size() < MIN_GEOMETRIC_SIZE) {
            return Collections.emptyList();
        }
        List<Double> normalNeural = extractNeuralEmbeddingWithConfig(context, uprightBitmap, face, 1.0f, false);
        if (normalNeural.size() < EXPECTED_EMBEDDING_DIM) {
            return Collections.emptyList();
        }
        List<List<Double>> candidates = new ArrayList<>(2);
        candidates.add(combineHybrid(geometric, normalNeural));

        List<Double> mirroredGeo = FaceVectorHelper.mirrorGeometricVector(geometric);
        List<Double> mirroredNeural = extractNeuralEmbeddingWithConfig(context, uprightBitmap, face, 1.0f, true);
        if (mirroredGeo.size() >= MIN_GEOMETRIC_SIZE && mirroredNeural.size() >= EXPECTED_EMBEDDING_DIM) {
            candidates.add(combineHybrid(mirroredGeo, mirroredNeural));
        }
        return candidates;
    }

    @NonNull
    public static List<Double> extractNeuralEmbedding(
            @NonNull Context context,
            @NonNull Bitmap uprightBitmap,
            @NonNull Face face
    ) {
        return extractNeuralEmbeddingWithConfig(context, uprightBitmap, face, 1.0f, false);
    }

    @NonNull
    private static List<Double> combineHybrid(@NonNull List<Double> geometric, @NonNull List<Double> neural) {
        List<Double> hybrid = new ArrayList<>(geometric.size() + neural.size());
        hybrid.addAll(geometric);
        hybrid.addAll(neural);
        return hybrid;
    }

    @NonNull
    private static List<Double> averageAndNormalizeEmbeddings(@NonNull List<List<Double>> embeddings) {
        int dim = embeddings.get(0).size();
        double[] acc = new double[dim];
        for (List<Double> emb : embeddings) {
            for (int i = 0; i < dim && i < emb.size(); i++) {
                acc[i] += emb.get(i);
            }
        }
        double sumSq = 0.0;
        for (int i = 0; i < dim; i++) {
            acc[i] /= embeddings.size();
            sumSq += acc[i] * acc[i];
        }
        double norm = Math.sqrt(sumSq);
        if (norm <= 1e-8) {
            return Collections.emptyList();
        }
        List<Double> out = new ArrayList<>(dim);
        for (int i = 0; i < dim; i++) {
            out.add(acc[i] / norm);
        }
        return out;
    }

    @NonNull
    private static List<Double> extractNeuralEmbeddingWithConfig(
            @NonNull Context context,
            @NonNull Bitmap uprightBitmap,
            @NonNull Face face,
            float cropScale,
            boolean flipHorizontal
    ) {
        Interpreter interpreter = getOrInitInterpreter(context.getApplicationContext());
        if (interpreter == null) {
            return Collections.emptyList();
        }

        Bitmap aligned = alignAndCropFace(uprightBitmap, face, cropScale, flipHorizontal);
        try {
            int[] pixels = new int[INPUT_SIZE * INPUT_SIZE];
            aligned.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE);

            // Compute patch luminance stats and gently stabilize harsh dim/overexposed lighting
            double lumSum = 0.0;
            double lumSqSum = 0.0;
            for (int pixel : pixels) {
                int r = (pixel >> 16) & 0xFF;
                int g = (pixel >> 8) & 0xFF;
                int b = pixel & 0xFF;
                double lum = 0.299 * r + 0.587 * g + 0.114 * b;
                lumSum += lum;
                lumSqSum += lum * lum;
            }
            int count = pixels.length;
            double meanLum = lumSum / count;
            double stdLum = Math.sqrt(Math.max(1.0, (lumSqSum / count) - (meanLum * meanLum)));
            boolean applyLightFix = meanLum < 102.0 || meanLum > 158.0 || stdLum < 34.0;
            float gain = applyLightFix
                    ? (float) Math.max(0.78, Math.min(1.42, 46.0 / Math.max(16.0, stdLum)))
                    : 1.0f;

            ByteBuffer inputBuffer = ByteBuffer.allocateDirect(4 * INPUT_SIZE * INPUT_SIZE * 3);
            inputBuffer.order(ByteOrder.nativeOrder());
            for (int pixel : pixels) {
                int rawR = (pixel >> 16) & 0xFF;
                int rawG = (pixel >> 8) & 0xFF;
                int rawB = pixel & 0xFF;
                float r = stabilizeChannel(rawR, applyLightFix, (float) meanLum, gain);
                float g = stabilizeChannel(rawG, applyLightFix, (float) meanLum, gain);
                float b = stabilizeChannel(rawB, applyLightFix, (float) meanLum, gain);
                inputBuffer.putFloat((r - 128.0f) / 128.0f);
                inputBuffer.putFloat((g - 128.0f) / 128.0f);
                inputBuffer.putFloat((b - 128.0f) / 128.0f);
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

    private static float stabilizeChannel(int raw, boolean applyFix, float meanLum, float gain) {
        if (!applyFix) {
            return (float) raw;
        }
        float adjusted = (raw - meanLum) * gain + 127.5f;
        float clamped = Math.max(0.0f, Math.min(255.0f, adjusted));
        // Softly blend toward normalized brightness so natural facial shading is preserved
        return 0.65f * clamped + 0.35f * raw;
    }

    @NonNull
    private static Bitmap alignAndCropFace(
            @NonNull Bitmap source,
            @NonNull Face face,
            float cropScale,
            boolean flipHorizontal
    ) {
        FaceLandmark leftEyeLm = face.getLandmark(FaceLandmark.LEFT_EYE);
        FaceLandmark rightEyeLm = face.getLandmark(FaceLandmark.RIGHT_EYE);
        Matrix matrix = new Matrix();

        if (leftEyeLm != null && rightEyeLm != null) {
            PointF p1 = leftEyeLm.getPosition();
            PointF p2 = rightEyeLm.getPosition();
            PointF screenLeft = p1.x <= p2.x ? p1 : p2;
            PointF screenRight = p1.x <= p2.x ? p2 : p1;
            double dx = screenRight.x - screenLeft.x;
            double dy = screenRight.y - screenLeft.y;
            double eyeDist = Math.hypot(dx, dy);

            if (eyeDist >= 12.0) {
                float midEyeX = (screenLeft.x + screenRight.x) / 2f;
                float midEyeY = (screenLeft.y + screenRight.y) / 2f;
                double rollDeg = Math.toDegrees(Math.atan2(dy, dx));
                // Anchor eyes consistently at 36% width & 40% height inside the 112x112 patch
                float scale = (float) ((INPUT_SIZE * 0.36 * cropScale) / eyeDist);
                matrix.postTranslate(-midEyeX, -midEyeY);
                matrix.postRotate((float) -rollDeg);
                matrix.postScale(flipHorizontal ? -scale : scale, scale);
                matrix.postTranslate(INPUT_SIZE / 2f, INPUT_SIZE * 0.40f);
                return renderAlignedBitmap(source, matrix);
            }
        }

        Rect box = face.getBoundingBox();
        float centerX = box.exactCenterX();
        float centerY = box.exactCenterY();
        float side = Math.max(box.width(), box.height()) * 1.15f;
        if (side < 40f) {
            side = Math.min(source.getWidth(), source.getHeight()) * 0.7f;
        }
        float scale = (INPUT_SIZE * cropScale) / Math.max(40f, side);
        matrix.postTranslate(-centerX, -centerY);
        matrix.postScale(flipHorizontal ? -scale : scale, scale);
        matrix.postTranslate(INPUT_SIZE / 2f, INPUT_SIZE / 2f);
        return renderAlignedBitmap(source, matrix);
    }

    @NonNull
    private static Bitmap renderAlignedBitmap(@NonNull Bitmap source, @NonNull Matrix matrix) {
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
