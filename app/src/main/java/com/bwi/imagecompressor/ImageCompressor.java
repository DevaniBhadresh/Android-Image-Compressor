package com.bwi.imagecompressor;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.net.Uri;

import androidx.exifinterface.media.ExifInterface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

public class ImageCompressor {

    private static final int MAX_DIMENSION = 2560;

    public static File compressImage(
            ContentResolver resolver,
            Uri imageUri,
            File outputFile,
            int quality
    ) throws Exception {

        BitmapFactory.Options options = new BitmapFactory.Options();

        options.inJustDecodeBounds = true;

        try (InputStream input = resolver.openInputStream(imageUri)) {
            if (input == null) {
                throw new Exception("Unable to open image");
            }

            BitmapFactory.decodeStream(input, null, options);
        }

        int width = options.outWidth;
        int height = options.outHeight;

        if (width <= 0 || height <= 0) {
            throw new Exception("Invalid image");
        }

        options.inSampleSize = calculateInSampleSize(
                width,
                height,
                MAX_DIMENSION
        );

        options.inJustDecodeBounds = false;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;

        Bitmap bitmap;

        try (InputStream input = resolver.openInputStream(imageUri)) {
            if (input == null) {
                throw new Exception("Unable to decode image");
            }

            bitmap = BitmapFactory.decodeStream(input, null, options);
        }

        if (bitmap == null) {
            throw new Exception("Image decoding failed");
        }

        Bitmap rotatedBitmap = rotateImageIfRequired(
                resolver,
                imageUri,
                bitmap
        );

        Bitmap finalBitmap = resizeBitmap(
                rotatedBitmap,
                MAX_DIMENSION
        );

        // JPEG does not support transparency.
        // Draw on white background to avoid black transparent areas.

        Bitmap jpegBitmap = Bitmap.createBitmap(
                finalBitmap.getWidth(),
                finalBitmap.getHeight(),
                Bitmap.Config.ARGB_8888
        );

        Canvas canvas = new Canvas(jpegBitmap);
        canvas.drawColor(Color.WHITE);

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        canvas.drawBitmap(finalBitmap, 0, 0, paint);

        try (FileOutputStream outputStream =
                     new FileOutputStream(outputFile)) {

            boolean success = jpegBitmap.compress(
                    Bitmap.CompressFormat.JPEG,
                    quality,
                    outputStream
            );

            outputStream.flush();

            if (!success) {
                throw new Exception("Compression failed");
            }
        } finally {

            jpegBitmap.recycle();

            if (finalBitmap != bitmap) {
                finalBitmap.recycle();
            }

            if (rotatedBitmap != bitmap) {
                rotatedBitmap.recycle();
            }

            bitmap.recycle();
        }

        return outputFile;
    }

    private static int calculateInSampleSize(
            int width,
            int height,
            int maxDimension
    ) {

        int sampleSize = 1;

        while (width / sampleSize > maxDimension * 2 ||
                height / sampleSize > maxDimension * 2) {

            sampleSize *= 2;
        }

        return sampleSize;
    }

    private static Bitmap resizeBitmap(
            Bitmap bitmap,
            int maxDimension
    ) {

        int width = bitmap.getWidth();
        int height = bitmap.getHeight();

        int largest = Math.max(width, height);

        if (largest <= maxDimension) {
            return bitmap;
        }

        float ratio = (float) maxDimension / largest;

        int newWidth = Math.round(width * ratio);
        int newHeight = Math.round(height * ratio);

        return Bitmap.createScaledBitmap(
                bitmap,
                newWidth,
                newHeight,
                true
        );
    }

    private static Bitmap rotateImageIfRequired(
            ContentResolver resolver,
            Uri uri,
            Bitmap bitmap
    ) throws Exception {

        int orientation = ExifInterface.ORIENTATION_NORMAL;

        try (InputStream input = resolver.openInputStream(uri)) {

            if (input != null) {

                ExifInterface exif = new ExifInterface(input);

                orientation = exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                );
            }
        }

        Matrix matrix = new Matrix();

        switch (orientation) {

            case ExifInterface.ORIENTATION_ROTATE_90:
                matrix.postRotate(90);
                break;

            case ExifInterface.ORIENTATION_ROTATE_180:
                matrix.postRotate(180);
                break;

            case ExifInterface.ORIENTATION_ROTATE_270:
                matrix.postRotate(270);
                break;

            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                matrix.preScale(-1, 1);
                break;

            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                matrix.preScale(1, -1);
                break;

            default:
                return bitmap;
        }

        return Bitmap.createBitmap(
                bitmap,
                0,
                0,
                bitmap.getWidth(),
                bitmap.getHeight(),
                matrix,
                true
        );
    }
}
