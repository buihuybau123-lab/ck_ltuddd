package com.tdtu.bankingapp.util;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.PointF;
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
 * Facial biometric geometry extraction, verification, and EXIF-safe image encoding helpers.
 */
public final class FaceVectorHelper {

    private FaceVectorHelper() {
    }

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

        double eyeDist = Math.hypot(rightEye.x - leftEye.x, rightEye.y - leftEye.y);
        if (eyeDist <= 1.0) {
            return Collections.emptyList();
        }

        double midEyeX = (leftEye.x + rightEye.x) / 2.0;
        double midEyeY = (leftEye.y + rightEye.y) / 2.0;

        double noseDist = Math.hypot(nose.x - midEyeX, nose.y - midEyeY) / eyeDist;
        double mouthWidth = Math.hypot(mouthRight.x - mouthLeft.x, mouthRight.y - mouthLeft.y) / eyeDist;
        double midMouthX = (mouthLeft.x + mouthRight.x) / 2.0;
        double midMouthY = (mouthLeft.y + mouthRight.y) / 2.0;
        double eyeToMouth = Math.hypot(midMouthX - midEyeX, midMouthY - midEyeY) / eyeDist;
        double noseToMouth = Math.hypot(midMouthX - nose.x, midMouthY - nose.y) / eyeDist;
        double leftEyeToNose = Math.hypot(nose.x - leftEye.x, nose.y - leftEye.y) / eyeDist;
        double rightEyeToNose = Math.hypot(nose.x - rightEye.x, nose.y - rightEye.y) / eyeDist;

        return Arrays.asList(noseDist, mouthWidth, eyeToMouth, noseToMouth, leftEyeToNose, rightEyeToNose);
    }

    public static boolean isFaceMatch(@NonNull List<Double> enrolled, @NonNull List<Double> candidate) {
        if (enrolled.isEmpty() || candidate.isEmpty()) {
            return false;
        }
        return SecurityCryptoHelper.cosineSimilarity(enrolled, candidate) >= 0.96;
    }

    @Nullable
    public static Bitmap decodeAndNormalizePhoto(@NonNull File file) {
        Bitmap raw = BitmapFactory.decodeFile(file.getAbsolutePath());
        if (raw == null) {
            return null;
        }
        int rotationDegrees = 0;
        try {
            ExifInterface exif = new ExifInterface(file.getAbsolutePath());
            int orientation = exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
            );
            if (orientation == ExifInterface.ORIENTATION_ROTATE_90) rotationDegrees = 90;
            else if (orientation == ExifInterface.ORIENTATION_ROTATE_180) rotationDegrees = 180;
            else if (orientation == ExifInterface.ORIENTATION_ROTATE_270) rotationDegrees = 270;
        } catch (Exception ignored) {
        }

        Bitmap oriented = raw;
        if (rotationDegrees != 0) {
            Matrix matrix = new Matrix();
            matrix.postRotate(rotationDegrees);
            oriented = Bitmap.createBitmap(raw, 0, 0, raw.getWidth(), raw.getHeight(), matrix, true);
        }

        int maxDim = 640;
        if (oriented.getWidth() > maxDim || oriented.getHeight() > maxDim) {
            float scale = Math.min((float) maxDim / oriented.getWidth(), (float) maxDim / oriented.getHeight());
            int w = Math.max(1, Math.round(oriented.getWidth() * scale));
            int h = Math.max(1, Math.round(oriented.getHeight() * scale));
            return Bitmap.createScaledBitmap(oriented, w, h, true);
        }
        return oriented;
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
