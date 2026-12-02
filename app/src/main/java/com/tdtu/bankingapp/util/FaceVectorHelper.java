package com.tdtu.bankingapp.util;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.PointF;
import android.graphics.Rect;
import android.media.ExifInterface;
import android.util.Base64;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceLandmark;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Discriminative canonical facial geometry extraction, strict similarity matching,
 * and full 8-orientation EXIF + aspect-preserving crop helpers.
 */
public final class FaceVectorHelper {

    public static final int MIN_FEATURE_COUNT = 12;
    public static final int MIN_DEEP_HYBRID_COUNT = 524;
    private static final int CORE_GEO_COUNT = 8;
    // Calibrated on InsightFace ArcFace (w600k_mbf.onnx 512-D): strangers max <= 0.23, same person >= 0.65..0.93
    private static final double MIN_DEEP_COSINE = 0.50;
    private static final double HIGH_CONFIDENCE_COSINE = 0.65;
    private static final double MAX_CORE_GEO_RMSE = 0.22;
    private static final double MAX_CORE_GEO_DIFF = 0.42;
    private static final double MAX_EXPR_GEO_DIFF = 0.70;
    private static final double MAX_HIGH_CONF_GEO_RMSE = 0.34;

    private FaceVectorHelper() {
    }

    /**
     * Extracts a rotation-, translation-, and scale-invariant 12-D facial geometry vector
     * aligned to the eye axis.
     */
    @NonNull
    public static List<Double> extractFaceVector(@NonNull Face face) {
        FaceLandmark leftEyeLm = face.getLandmark(FaceLandmark.LEFT_EYE);
        FaceLandmark rightEyeLm = face.getLandmark(FaceLandmark.RIGHT_EYE);
        FaceLandmark noseLm = face.getLandmark(FaceLandmark.NOSE_BASE);
        FaceLandmark mouthLeftLm = face.getLandmark(FaceLandmark.MOUTH_LEFT);
        FaceLandmark mouthRightLm = face.getLandmark(FaceLandmark.MOUTH_RIGHT);

        if (leftEyeLm == null || rightEyeLm == null || noseLm == null
                || mouthLeftLm == null || mouthRightLm == null) {
            return Collections.emptyList();
        }

        PointF leftEye = leftEyeLm.getPosition();
        PointF rightEye = rightEyeLm.getPosition();
        PointF nose = noseLm.getPosition();
        PointF mouthLeft = mouthLeftLm.getPosition();
        PointF mouthRight = mouthRightLm.getPosition();

        double dxEye = rightEye.x - leftEye.x;
        double dyEye = rightEye.y - leftEye.y;
        double eyeDist = Math.hypot(dxEye, dyEye);
        if (eyeDist <= 1.0) {
            return Collections.emptyList();
        }

        double midEyeX = (leftEye.x + rightEye.x) / 2.0;
        double midEyeY = (leftEye.y + rightEye.y) / 2.0;
        double cosT = dxEye / eyeDist;
        double sinT = dyEye / eyeDist;

        // Always orient vertical perpendicular axis v toward the mouth so horizontal
        // camera mirroring never flips v upside down.
        double mouthMidImgX = (mouthLeft.x + mouthRight.x) / 2.0;
        double mouthMidImgY = (mouthLeft.y + mouthRight.y) / 2.0;
        double perpX = -sinT;
        double perpY = cosT;
        double dotDown = (mouthMidImgX - midEyeX) * perpX + (mouthMidImgY - midEyeY) * perpY;
        double downX = dotDown >= 0.0 ? perpX : -perpX;
        double downY = dotDown >= 0.0 ? perpY : -perpY;

        // Canonical projection normalized by inter-ocular distance:
        // u = along eye line (left -> right), v = downward toward mouth
        double[] noseUV = toCanonical(nose, midEyeX, midEyeY, cosT, sinT, downX, downY, eyeDist);
        double[] mlUV = toCanonical(mouthLeft, midEyeX, midEyeY, cosT, sinT, downX, downY, eyeDist);
        double[] mrUV = toCanonical(mouthRight, midEyeX, midEyeY, cosT, sinT, downX, downY, eyeDist);

        double mouthCenterU = (mlUV[0] + mrUV[0]) / 2.0;
        double mouthCenterV = (mlUV[1] + mrUV[1]) / 2.0;
        double mouthWidth = Math.hypot(mrUV[0] - mlUV[0], mrUV[1] - mlUV[1]);
        double noseToMouth = Math.hypot(mouthCenterU - noseUV[0], mouthCenterV - noseUV[1]);
        double leftEyeToMouthLeft = Math.hypot(mlUV[0] + 0.5, mlUV[1]);
        double rightEyeToMouthRight = Math.hypot(mrUV[0] - 0.5, mrUV[1]);

        Rect box = face.getBoundingBox();
        double faceWidthRatio = box.width() > 0 ? (box.width() / eyeDist) : 2.1;
        double faceAspectRatio = box.width() > 0 ? ((double) box.height() / box.width()) : 1.25;

        FaceLandmark mouthBottomLm = face.getLandmark(FaceLandmark.MOUTH_BOTTOM);
        double mouthBottomV = mouthBottomLm != null
                ? toCanonical(mouthBottomLm.getPosition(), midEyeX, midEyeY, cosT, sinT, downX, downY, eyeDist)[1]
                : (mouthCenterV + 0.12);

        FaceLandmark leftCheekLm = face.getLandmark(FaceLandmark.LEFT_CHEEK);
        FaceLandmark rightCheekLm = face.getLandmark(FaceLandmark.RIGHT_CHEEK);
        double cheekSpan = (leftCheekLm != null && rightCheekLm != null)
                ? Math.hypot(
                        rightCheekLm.getPosition().x - leftCheekLm.getPosition().x,
                        rightCheekLm.getPosition().y - leftCheekLm.getPosition().y
                ) / eyeDist
                : faceWidthRatio * 0.65;

        return Arrays.asList(
                noseUV[0],
                noseUV[1],
                mouthCenterU,
                mouthCenterV,
                mouthWidth,
                noseToMouth,
                leftEyeToMouthLeft,
                rightEyeToMouthRight,
                faceWidthRatio,
                faceAspectRatio,
                mouthBottomV,
                cheekSpan
        );
    }

    private static double[] toCanonical(
            PointF p,
            double midEyeX,
            double midEyeY,
            double cosT,
            double sinT,
            double downX,
            double downY,
            double eyeDist
    ) {
        double dx = p.x - midEyeX;
        double dy = p.y - midEyeY;
        double u = (dx * cosT + dy * sinT) / eyeDist;
        double v = (dx * downX + dy * downY) / eyeDist;
        return new double[]{u, v};
    }

    public static boolean hasDeepProfile(@Nullable List<Double> vector) {
        return vector != null && vector.size() >= MIN_DEEP_HYBRID_COUNT;
    }

    /**
     * Computes cosine similarity over the neural embedding suffix [12 .. n).
     */
    public static double computeDeepCosineSimilarity(@NonNull List<Double> enrolled, @NonNull List<Double> candidate) {
        if (enrolled.size() < MIN_DEEP_HYBRID_COUNT
                || candidate.size() < MIN_DEEP_HYBRID_COUNT
                || enrolled.size() != candidate.size()) {
            return 0.0;
        }
        double dot = 0.0;
        double normA = 0.0;
        double normB = 0.0;
        for (int i = MIN_FEATURE_COUNT; i < enrolled.size(); i++) {
            double a = enrolled.get(i);
            double b = candidate.get(i);
            dot += a * b;
            normA += a * a;
            normB += b * b;
        }
        double denom = Math.sqrt(normA) * Math.sqrt(normB);
        return denom > 1e-8 ? (dot / denom) : 0.0;
    }

    /**
     * Returns a horizontally mirrored copy of a canonical 12-D geometry vector so front-camera
     * still-vs-preview mirror orientation differences do not break matching.
     */
    @NonNull
    public static List<Double> mirrorGeometricVector(@NonNull List<Double> geo) {
        if (geo.size() < MIN_FEATURE_COUNT) {
            return Collections.emptyList();
        }
        java.util.ArrayList<Double> out = new java.util.ArrayList<>(geo);
        // Indices 0 (noseUV.u) and 2 (mouthCenterU) flip horizontally across the eye midline
        out.set(0, -geo.get(0));
        out.set(2, -geo.get(2));
        // Swap left-eye-to-mouth-left (6) and right-eye-to-mouth-right (7)
        out.set(6, geo.get(7));
        out.set(7, geo.get(6));
        return out;
    }

    /**
     * Computes calibrated 0..100 match confidence combining InsightFace ArcFace 512-D cosine
     * similarity with core eye-aligned facial geometry stability.
     */
    public static int computeMatchScorePercent(@NonNull List<Double> enrolled, @NonNull List<Double> candidate) {
        if (enrolled.size() < MIN_DEEP_HYBRID_COUNT || enrolled.size() != candidate.size()) {
            return 0;
        }
        double[] geoStats = computeGeometricStats(enrolled, candidate);
        double coreRmse = geoStats[0];
        double deepCos = computeDeepCosineSimilarity(enrolled, candidate);

        double neuralScore = Math.max(0.0, Math.min(1.0, (deepCos - 0.18) / 0.55));
        double geoScore = Math.max(0.0, 1.0 - (coreRmse / 0.45));
        double combined = 0.88 * neuralScore + 0.12 * geoScore;
        return (int) Math.round(Math.max(0.0, Math.min(100.0, combined * 100.0)));
    }

    public static boolean isFaceMatch(@NonNull List<Double> enrolled, @NonNull List<Double> candidate) {
        if (enrolled.size() < MIN_DEEP_HYBRID_COUNT
                || candidate.size() < MIN_DEEP_HYBRID_COUNT
                || enrolled.size() != candidate.size()) {
            return false;
        }
        double deepCos = computeDeepCosineSimilarity(enrolled, candidate);
        if (deepCos < MIN_DEEP_COSINE) {
            return false;
        }
        double[] geoStats = computeGeometricStats(enrolled, candidate);
        double coreRmse = geoStats[0];
        double coreMaxDiff = geoStats[1];
        double exprMaxDiff = geoStats[2];

        // Strong neural match tolerates wider smiles/head tilt while blocking impossible face geometry
        if (deepCos >= HIGH_CONFIDENCE_COSINE) {
            return coreRmse <= MAX_HIGH_CONF_GEO_RMSE;
        }
        return coreRmse <= MAX_CORE_GEO_RMSE
                && coreMaxDiff <= MAX_CORE_GEO_DIFF
                && exprMaxDiff <= MAX_EXPR_GEO_DIFF;
    }

    /**
     * Computes [coreRmse(0..7), coreMaxDiff(0..7), exprMaxDiff(8..11)] so natural smiling or
     * bounding-box shifts in indices 8..11 do not falsely lock out the account owner.
     */
    private static double[] computeGeometricStats(@NonNull List<Double> enrolled, @NonNull List<Double> candidate) {
        double coreSumSq = 0.0;
        double coreMaxDiff = 0.0;
        double exprMaxDiff = 0.0;
        for (int i = 0; i < MIN_FEATURE_COUNT; i++) {
            double diff = Math.abs(enrolled.get(i) - candidate.get(i));
            if (i < CORE_GEO_COUNT) {
                if (diff > coreMaxDiff) coreMaxDiff = diff;
                coreSumSq += diff * diff;
            } else {
                if (diff > exprMaxDiff) exprMaxDiff = diff;
            }
        }
        return new double[]{Math.sqrt(coreSumSq / CORE_GEO_COUNT), coreMaxDiff, exprMaxDiff};
    }

    @Nullable
    public static Bitmap decodeAndNormalizePhoto(@NonNull File file) {
        Bitmap raw = BitmapFactory.decodeFile(file.getAbsolutePath());
        if (raw == null) {
            return null;
        }
        Matrix matrix = new Matrix();
        boolean hasTransform = false;
        try {
            ExifInterface exif = new ExifInterface(file.getAbsolutePath());
            int orientation = exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
            );
            switch (orientation) {
                case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                    matrix.setScale(-1f, 1f);
                    hasTransform = true;
                    break;
                case ExifInterface.ORIENTATION_ROTATE_180:
                    matrix.setRotate(180f);
                    hasTransform = true;
                    break;
                case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                    matrix.setScale(1f, -1f);
                    hasTransform = true;
                    break;
                case ExifInterface.ORIENTATION_TRANSPOSE:
                    matrix.setRotate(90f);
                    matrix.postScale(-1f, 1f);
                    hasTransform = true;
                    break;
                case ExifInterface.ORIENTATION_ROTATE_90:
                    matrix.setRotate(90f);
                    hasTransform = true;
                    break;
                case ExifInterface.ORIENTATION_TRANSVERSE:
                    matrix.setRotate(-90f);
                    matrix.postScale(-1f, 1f);
                    hasTransform = true;
                    break;
                case ExifInterface.ORIENTATION_ROTATE_270:
                    matrix.setRotate(270f);
                    hasTransform = true;
                    break;
                default:
                    break;
            }
        } catch (Exception ignored) {
        }

        Bitmap oriented = hasTransform
                ? Bitmap.createBitmap(raw, 0, 0, raw.getWidth(), raw.getHeight(), matrix, true)
                : raw;

        int maxDim = 720;
        if (oriented.getWidth() > maxDim || oriented.getHeight() > maxDim) {
            float scale = Math.min((float) maxDim / oriented.getWidth(), (float) maxDim / oriented.getHeight());
            int w = Math.max(1, Math.round(oriented.getWidth() * scale));
            int h = Math.max(1, Math.round(oriented.getHeight() * scale));
            return Bitmap.createScaledBitmap(oriented, w, h, true);
        }
        return oriented;
    }

    @NonNull
    public static Bitmap transformBitmap(@NonNull Bitmap source, float rotationDegrees, boolean flipHorizontal) {
        Matrix m = new Matrix();
        if (rotationDegrees != 0f) {
            m.postRotate(rotationDegrees);
        }
        if (flipHorizontal) {
            m.postScale(-1f, 1f);
        }
        return Bitmap.createBitmap(source, 0, 0, source.getWidth(), source.getHeight(), m, true);
    }

    @NonNull
    public static Bitmap centerCropSquare(@NonNull Bitmap source, int sizePx) {
        int dim = Math.min(source.getWidth(), source.getHeight());
        int x = (source.getWidth() - dim) / 2;
        int y = (source.getHeight() - dim) / 2;
        Bitmap square = Bitmap.createBitmap(source, x, y, dim, dim);
        return Bitmap.createScaledBitmap(square, sizePx, sizePx, true);
    }

    @NonNull
    public static byte[] bitmapToJpegBytes(@NonNull Bitmap bitmap, int quality) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out);
        return out.toByteArray();
    }

    @Nullable
    public static Bitmap decodeDataUriBitmap(@Nullable String dataUri) {
        if (dataUri == null || !dataUri.startsWith("data:image")) {
            return null;
        }
        int commaIdx = dataUri.indexOf(',');
        if (commaIdx < 0 || commaIdx + 1 >= dataUri.length()) {
            return null;
        }
        try {
            byte[] decoded = Base64.decode(dataUri.substring(commaIdx + 1), Base64.DEFAULT);
            return BitmapFactory.decodeByteArray(decoded, 0, decoded.length);
        } catch (Exception e) {
            return null;
        }
    }
}
