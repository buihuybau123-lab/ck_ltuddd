package com.tdtu.bankingapp.util;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PointF;
import android.graphics.Rect;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceLandmark;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * ONNX Runtime InsightFace ArcFace (w600k_mbf.onnx, WebFace600K 512-D L2-normalized embedding)
 * combined with 12-D canonical facial geometry into a 524-D hybrid biometric template.
 */
public final class DeepFaceEmbeddingHelper {

    public static final String MODEL_ASSET = "w600k_mbf.onnx";
    public static final int INPUT_SIZE = 112;
    public static final int MIN_GEOMETRIC_SIZE = FaceVectorHelper.MIN_FEATURE_COUNT;
    public static final int EXPECTED_EMBEDDING_DIM = 512;
    public static final int MIN_DEEP_HYBRID_SIZE = MIN_GEOMETRIC_SIZE + EXPECTED_EMBEDDING_DIM;

    // Standard InsightFace ArcFace 112x112 5-point alignment template:
    // [left_eye, right_eye, nose, mouth_left, mouth_right] in viewer coordinates.
    private static final double[][] ARCFACE_REF = new double[][]{
            {38.2946, 51.6963},
            {73.5318, 51.5014},
            {56.0252, 71.7366},
            {41.5493, 92.3655},
            {70.7299, 92.2041}
    };

    private static volatile OrtEnvironment cachedEnv;
    private static volatile OrtSession cachedSession;

    private DeepFaceEmbeddingHelper() {
    }

    /**
     * Extracts [12-D canonical geometry] + [512-D L2-normalized InsightFace ArcFace embedding]
     * from an upright bitmap and ML Kit face landmarks.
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
     * Builds a multi-scale averaged 524-D centroid template during eKYC enrollment so later scans
     * handle natural camera distance changes cleanly without weakening identity separation.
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

        float[] scales = new float[]{0.95f, 1.0f, 1.05f};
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
     * Produces upright + horizontally mirrored 524-D ArcFace candidates to handle OEM front-camera
     * mirroring differences between still eKYC capture and live camera frames.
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
        OrtSession session = getOrInitSession(context.getApplicationContext());
        if (session == null || cachedEnv == null) {
            return Collections.emptyList();
        }

        Bitmap aligned = alignAndCropFace(uprightBitmap, face, cropScale, flipHorizontal);
        try {
            int hw = INPUT_SIZE * INPUT_SIZE;
            int[] pixels = new int[hw];
            aligned.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE);

            // InsightFace w600k_mbf expects NCHW [1, 3, 112, 112] RGB in [-1, 1] via (pixel - 127.5) / 127.5
            float[] nchw = new float[3 * hw];
            for (int i = 0; i < hw; i++) {
                int pixel = pixels[i];
                nchw[i] = (((pixel >> 16) & 0xFF) - 127.5f) / 127.5f;
                nchw[hw + i] = (((pixel >> 8) & 0xFF) - 127.5f) / 127.5f;
                nchw[2 * hw + i] = ((pixel & 0xFF) - 127.5f) / 127.5f;
            }

            String inputName = session.getInputNames().iterator().next();
            long[] shape = new long[]{1L, 3L, INPUT_SIZE, INPUT_SIZE};
            float[][] output;
            try (OnnxTensor tensor = OnnxTensor.createTensor(cachedEnv, FloatBuffer.wrap(nchw), shape);
                 OrtSession.Result result = session.run(Collections.singletonMap(inputName, tensor))) {
                output = (float[][]) result.get(0).getValue();
            }

            if (output == null || output.length == 0 || output[0] == null) {
                return Collections.emptyList();
            }
            float[] vec = output[0];
            double sumSq = 0.0;
            for (float v : vec) {
                sumSq += (double) v * v;
            }
            double norm = Math.sqrt(sumSq);
            if (norm <= 1e-8) {
                return Collections.emptyList();
            }

            List<Double> normalized = new ArrayList<>(vec.length);
            for (float v : vec) {
                normalized.add(v / norm);
            }
            return normalized;
        } catch (Exception e) {
            return Collections.emptyList();
        } finally {
            aligned.recycle();
        }
    }

    @NonNull
    private static Bitmap alignAndCropFace(
            @NonNull Bitmap source,
            @NonNull Face face,
            float cropScale,
            boolean flipHorizontal
    ) {
        Matrix simMatrix = buildFivePointSimilarityMatrix(face, cropScale, flipHorizontal);
        if (simMatrix != null) {
            return renderAlignedBitmap(source, simMatrix);
        }

        // Fallback to 2-eye alignment or bounding-box crop if a side landmark was missing
        Matrix matrix = new Matrix();
        FaceLandmark leftEyeLm = face.getLandmark(FaceLandmark.LEFT_EYE);
        FaceLandmark rightEyeLm = face.getLandmark(FaceLandmark.RIGHT_EYE);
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
                float scale = (float) ((INPUT_SIZE * 0.315 * cropScale) / eyeDist);
                matrix.postTranslate(-midEyeX, -midEyeY);
                matrix.postRotate((float) -rollDeg);
                matrix.postScale(flipHorizontal ? -scale : scale, scale);
                matrix.postTranslate(INPUT_SIZE / 2f, INPUT_SIZE * 0.46f);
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

    /**
     * Fits a closed-form 4-DOF similarity transform mapping 5 ML Kit landmarks to the canonical
     * 112x112 InsightFace ArcFace coordinate template.
     */
    @Nullable
    private static Matrix buildFivePointSimilarityMatrix(
            @NonNull Face face,
            float cropScale,
            boolean flipHorizontal
    ) {
        FaceLandmark leLm = face.getLandmark(FaceLandmark.LEFT_EYE);
        FaceLandmark reLm = face.getLandmark(FaceLandmark.RIGHT_EYE);
        FaceLandmark noseLm = face.getLandmark(FaceLandmark.NOSE_BASE);
        FaceLandmark mlLm = face.getLandmark(FaceLandmark.MOUTH_LEFT);
        FaceLandmark mrLm = face.getLandmark(FaceLandmark.MOUTH_RIGHT);
        if (leLm == null || reLm == null || noseLm == null || mlLm == null || mrLm == null) {
            return null;
        }

        PointF e1 = leLm.getPosition();
        PointF e2 = reLm.getPosition();
        PointF m1 = mlLm.getPosition();
        PointF m2 = mrLm.getPosition();
        PointF nose = noseLm.getPosition();

        double eyeMidX = (e1.x + e2.x) / 2.0;
        double eyeMidY = (e1.y + e2.y) / 2.0;
        double mouthMidX = (m1.x + m2.x) / 2.0;
        double mouthMidY = (m1.y + m2.y) / 2.0;
        double downX = mouthMidX - eyeMidX;
        double downY = mouthMidY - eyeMidY;

        double dx12 = e2.x - e1.x;
        double dy12 = e2.y - e1.y;
        // Rotate (e2 - e1) clockwise 90 deg (+Y is down); dot >= 0 confirms viewer left -> right order.
        double cwX = -dy12;
        double cwY = dx12;
        boolean e1IsScreenLeft = (cwX * downX + cwY * downY) >= 0.0;
        PointF screenLeftEye = e1IsScreenLeft ? e1 : e2;
        PointF screenRightEye = e1IsScreenLeft ? e2 : e1;

        double ux = screenRightEye.x - screenLeftEye.x;
        double uy = screenRightEye.y - screenLeftEye.y;
        double eyeDist = Math.hypot(ux, uy);
        if (eyeDist < 12.0) {
            return null;
        }

        double projM1 = (m1.x - eyeMidX) * ux + (m1.y - eyeMidY) * uy;
        double projM2 = (m2.x - eyeMidX) * ux + (m2.y - eyeMidY) * uy;
        PointF screenLeftMouth = projM1 <= projM2 ? m1 : m2;
        PointF screenRightMouth = projM1 <= projM2 ? m2 : m1;

        double[][] src = new double[][]{
                {screenLeftEye.x, screenLeftEye.y},
                {screenRightEye.x, screenRightEye.y},
                {nose.x, nose.y},
                {screenLeftMouth.x, screenLeftMouth.y},
                {screenRightMouth.x, screenRightMouth.y}
        };

        double srcMx = 0.0, srcMy = 0.0, dstMx = 0.0, dstMy = 0.0;
        double[][] dst = new double[5][2];
        for (int i = 0; i < 5; i++) {
            dst[i][0] = (ARCFACE_REF[i][0] - 56.0) * cropScale + 56.0;
            dst[i][1] = (ARCFACE_REF[i][1] - 56.0) * cropScale + 56.0;
            srcMx += src[i][0];
            srcMy += src[i][1];
            dstMx += dst[i][0];
            dstMy += dst[i][1];
        }
        srcMx /= 5.0;
        srcMy /= 5.0;
        dstMx /= 5.0;
        dstMy /= 5.0;

        double denom = 0.0, numA = 0.0, numB = 0.0;
        for (int i = 0; i < 5; i++) {
            double sx = src[i][0] - srcMx;
            double sy = src[i][1] - srcMy;
            double dx = dst[i][0] - dstMx;
            double dy = dst[i][1] - dstMy;
            denom += sx * sx + sy * sy;
            numA += sx * dx + sy * dy;
            numB += sx * dy - sy * dx;
        }
        if (denom < 1e-6) {
            return null;
        }
        double a = numA / denom;
        double b = numB / denom;
        if (a * a + b * b < 1e-6) {
            return null;
        }
        double tx = dstMx - (a * srcMx - b * srcMy);
        double ty = dstMy - (b * srcMx + a * srcMy);

        Matrix matrix = new Matrix();
        matrix.setValues(new float[]{
                (float) a, (float) -b, (float) tx,
                (float) b, (float) a, (float) ty,
                0f, 0f, 1f
        });
        if (flipHorizontal) {
            matrix.postScale(-1f, 1f, INPUT_SIZE / 2f, INPUT_SIZE / 2f);
        }
        return matrix;
    }

    @NonNull
    private static Bitmap renderAlignedBitmap(@NonNull Bitmap source, @NonNull Matrix matrix) {
        Bitmap target = Bitmap.createBitmap(INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(target);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        canvas.drawBitmap(source, matrix, paint);
        return target;
    }

    private static synchronized OrtSession getOrInitSession(@NonNull Context appContext) {
        if (cachedSession != null) {
            return cachedSession;
        }
        try {
            if (cachedEnv == null) {
                cachedEnv = OrtEnvironment.getEnvironment();
            }
            byte[] modelBytes = loadModelBytes(appContext);
            OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
            opts.setIntraOpNumThreads(2);
            cachedSession = cachedEnv.createSession(modelBytes, opts);
            return cachedSession;
        } catch (Exception e) {
            return null;
        }
    }

    @NonNull
    private static byte[] loadModelBytes(@NonNull Context context) throws Exception {
        try (InputStream is = context.getAssets().open(MODEL_ASSET);
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] chunk = new byte[16384];
            int read;
            while ((read = is.read(chunk)) != -1) {
                baos.write(chunk, 0, read);
            }
            return baos.toByteArray();
        }
    }
}
