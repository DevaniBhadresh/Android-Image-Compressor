package com.bwi.imagecompressor;

import android.content.ContentValues;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.slider.Slider;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private ImageView ivOriginal;
    private ImageView ivCompressed;

    private TextView tvOriginalSize;
    private TextView tvCompressedSize;
    private TextView tvSavings;
    private TextView tvQuality;

    private MaterialButton btnChoose;
    private MaterialButton btnCompress;

    private MaterialCardView cardResult;
    private MaterialButton btnSave;

    private ProgressBar progressBar;
    private Slider sliderQuality;

    private Uri selectedImageUri;
    private File compressedFile;

    private long originalSize = 0;

    private int compressionQuality = 65;

    private ExecutorService executorService;

    private ActivityResultLauncher<PickVisualMediaRequest>
            imagePickerLauncher;


    @Override
    protected void onCreate(Bundle savedInstanceState) {

        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_main);

        initializeViews();

        executorService = Executors.newSingleThreadExecutor();

        initializeImagePicker();

        initializeListeners();

        // Load default sample image
        loadDefaultImage();
    }


    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults
    ) {

        super.onRequestPermissionsResult(
                requestCode,
                permissions,
                grantResults
        );

        if (requestCode == REQUEST_STORAGE_PERMISSION) {

            if (grantResults.length > 0 &&
                    grantResults[0] ==
                            android.content.pm.PackageManager.PERMISSION_GRANTED) {

                saveImageToGallery();

            } else {

                Toast.makeText(
                        this,
                        R.string.strPermission,
                        Toast.LENGTH_SHORT
                ).show();
            }
        }
    }
    private void initializeViews() {

        ivOriginal = findViewById(R.id.ivOriginal);
        ivCompressed = findViewById(R.id.ivCompressed);

        tvOriginalSize = findViewById(R.id.tvOriginalSize);
        tvCompressedSize = findViewById(R.id.tvCompressedSize);

        tvSavings = findViewById(R.id.tvSavings);
        tvQuality = findViewById(R.id.tvQuality);

        btnChoose = findViewById(R.id.btnChoose);
        btnCompress = findViewById(R.id.btnCompress);

        cardResult = findViewById(R.id.cardResult);
        btnSave = findViewById(R.id.btnSave);

        progressBar = findViewById(R.id.progressBar);

        sliderQuality = findViewById(R.id.sliderQuality);
    }


    private void initializeImagePicker() {

        imagePickerLauncher = registerForActivityResult(
                new ActivityResultContracts.PickVisualMedia(),
                uri -> {

                    if (uri != null) {
                        onImageSelected(uri);
                    }

                }
        );
    }


    private void initializeListeners() {

        btnChoose.setOnClickListener(v -> openImagePicker());

        btnCompress.setOnClickListener(v -> compressSelectedImage());

        sliderQuality.addOnChangeListener(
                (slider, value, fromUser) -> {

                    compressionQuality = Math.round(value);

                    tvQuality.setText(
                            compressionQuality + "%"
                    );

                }
        );
        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                saveCompressedImage();
            }
        });
    }

    private void loadDefaultImage() {

        try {

            // Create URI for drawable resource
            Uri sampleUri = Uri.parse(
                    "android.resource://" +
                            getPackageName() +
                            "/" +
                            R.drawable.sample
            );

            // Load image into original preview
            onImageSelected(sampleUri);

            // Automatically start compression
            if (selectedImageUri != null) {
                compressSelectedImage();
            }

        } catch (Exception e) {

            e.printStackTrace();

            Toast.makeText(
                    this,
                    R.string.strUnableToLoad,
                    Toast.LENGTH_SHORT
            ).show();
        }
    }
    // Open Android Photo Picker

    private void openImagePicker() {

        imagePickerLauncher.launch(
                new PickVisualMediaRequest.Builder()
                        .setMediaType(
                                ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE
                        )
                        .build()
        );
    }


    // Image selected by user

    private void onImageSelected(Uri uri) {

        selectedImageUri = uri;

        compressedFile = null;

        cardResult.setVisibility(View.GONE);
        btnSave.setVisibility(View.GONE);

        ivCompressed.setImageResource(
                android.R.drawable.ic_menu_gallery
        );

        tvCompressedSize.setText("-- KB");

        btnCompress.setEnabled(false);


        try {

            originalSize = getFileSize(uri);

            Bitmap bitmap = decodeSampledBitmap(
                    uri,
                    1200,
                    1200
            );

            if (bitmap == null) {
                throw new Exception("Unable to load image");
            }

            ivOriginal.setImageBitmap(bitmap);

            tvOriginalSize.setText(
                    formatFileSize(originalSize)
            );

            btnCompress.setEnabled(true);

        } catch (Exception e) {

            Toast.makeText(
                    this,
                    R.string.strUnableToLoad,
                    Toast.LENGTH_SHORT
            ).show();

            selectedImageUri = null;
        }
    }


    // Read original image size

    private long getFileSize(Uri uri) throws Exception {

        try (android.content.res.AssetFileDescriptor afd =
                     getContentResolver().openAssetFileDescriptor(uri, "r")) {

            if (afd != null && afd.getLength() >= 0) {
                return afd.getLength();
            }
        }

        try (InputStream input =
                     getContentResolver().openInputStream(uri)) {

            if (input == null) {
                throw new Exception("Unable to read file");
            }

            long total = 0;
            byte[] buffer = new byte[8192];

            int read;

            while ((read = input.read(buffer)) != -1) {
                total += read;
            }

            return total;
        }
    }


    // Load a sampled bitmap for screen preview


    private Bitmap decodeSampledBitmap(
            Uri uri,
            int reqWidth,
            int reqHeight
    ) throws Exception {

        BitmapFactory.Options options =
                new BitmapFactory.Options();

        options.inJustDecodeBounds = true;

        try (InputStream input =
                     getContentResolver().openInputStream(uri)) {

            if (input == null) {
                throw new Exception("Cannot open image");
            }

            BitmapFactory.decodeStream(input, null, options);
        }

        int sampleSize = 1;

        while (options.outWidth / sampleSize > reqWidth ||
                options.outHeight / sampleSize > reqHeight) {

            sampleSize *= 2;
        }

        options.inSampleSize = sampleSize;
        options.inJustDecodeBounds = false;

        Bitmap bitmap;

        try (InputStream input =
                     getContentResolver().openInputStream(uri)) {

            if (input == null) {
                throw new Exception("Cannot decode image");
            }

            bitmap = BitmapFactory.decodeStream(
                    input,
                    null,
                    options
            );
        }

        if (bitmap == null) {
            throw new Exception("Bitmap decoding failed");
        }

        // Correct EXIF orientation
        return rotateBitmapIfRequired(uri, bitmap);
    }


    private Bitmap rotateBitmapIfRequired(
            Uri uri,
            Bitmap bitmap
    ) throws Exception {

        int orientation = ExifInterface.ORIENTATION_NORMAL;

        try (InputStream input =
                     getContentResolver().openInputStream(uri)) {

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

            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                matrix.setScale(-1f, 1f);
                break;

            case ExifInterface.ORIENTATION_ROTATE_180:
                matrix.setRotate(180);
                break;

            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                matrix.setScale(1f, -1f);
                break;

            case ExifInterface.ORIENTATION_TRANSPOSE:
                matrix.setRotate(90);
                matrix.postScale(-1f, 1f);
                break;

            case ExifInterface.ORIENTATION_ROTATE_90:
                matrix.setRotate(90);
                break;

            case ExifInterface.ORIENTATION_TRANSVERSE:
                matrix.setRotate(-90);
                matrix.postScale(-1f, 1f);
                break;

            case ExifInterface.ORIENTATION_ROTATE_270:
                matrix.setRotate(270);
                break;

            default:
                return bitmap;
        }

        Bitmap rotatedBitmap = Bitmap.createBitmap(
                bitmap,
                0,
                0,
                bitmap.getWidth(),
                bitmap.getHeight(),
                matrix,
                true
        );

        // Release original bitmap if a new bitmap was created.
        if (rotatedBitmap != bitmap) {
            bitmap.recycle();
        }

        return rotatedBitmap;
    }



    // Compress image in background

    private void compressSelectedImage() {

        if (selectedImageUri == null) {

            Toast.makeText(
                    this,
                    R.string.strPleaseChooseImage,
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        setLoading(true);

        final Uri imageUri = selectedImageUri;
        final int quality = compressionQuality;

        executorService.execute(() -> {

            try {

                File outputDirectory = new File(
                        getCacheDir(),
                        "compressed_images"
                );

                if (!outputDirectory.exists()) {
                    outputDirectory.mkdirs();
                }

                File outputFile = new File(
                        outputDirectory,
                        "compressed_" + System.currentTimeMillis() + ".jpg"
                );

                ImageCompressor.compressImage(
                        getContentResolver(),
                        imageUri,
                        outputFile,
                        quality
                );

                runOnUiThread(() -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    compressedFile = outputFile;

                    showCompressionResult(outputFile);

                    setLoading(false);

                });

            } catch (Exception e) {

                runOnUiThread(() -> {

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    setLoading(false);

                    Toast.makeText(
                            MainActivity.this,
                            "Compression failed: " + e.getMessage(),
                            Toast.LENGTH_LONG
                    ).show();

                });

            }

        });
    }


    // Display compressed image and result

    private void showCompressionResult(File file) {

        Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath());

        if (bitmap == null) {

            Toast.makeText(
                    this,
                    R.string.strUnableToDisplay,
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        ivCompressed.setImageBitmap(bitmap);

        long compressedSize = file.length();

        tvCompressedSize.setText(
                formatFileSize(compressedSize)
        );

        if (originalSize > 0) {

            double savedPercentage =
                    ((double) (originalSize - compressedSize)
                            / originalSize) * 100.0;

            if (savedPercentage >= 0) {

                tvSavings.setText(
                        String.format(
                                Locale.getDefault(),
                                "%.1f%% smaller",
                                savedPercentage
                        )
                );

            } else {

                tvSavings.setText(
                        "File size increased by " +
                                String.format(
                                        Locale.getDefault(),
                                        "%.1f%%",
                                        Math.abs(savedPercentage)
                                )
                );
            }
        }

        cardResult.setVisibility(View.VISIBLE);
        btnSave.setVisibility(View.VISIBLE);
        Toast.makeText(
                this,
                R.string.strCompressedSuccess,
                Toast.LENGTH_SHORT
        ).show();
    }



    private static final int REQUEST_STORAGE_PERMISSION = 101;

    private void saveCompressedImage() {

        if (compressedFile == null || !compressedFile.exists()) {

            Toast.makeText(
                    this,
                    R.string.strCompressImageFirst,
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        // Android 9 and below require storage permission.
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                checkSelfPermission(
                        android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED) {

            requestPermissions(
                    new String[]{
                            android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                    },
                    REQUEST_STORAGE_PERMISSION
            );

            return;
        }

        saveImageToGallery();
    }


    private void saveImageToGallery() {

        try {

            String fileName = "Compressed_" +
                    System.currentTimeMillis() + ".jpg";

            ContentValues values = new ContentValues();

            values.put(
                    MediaStore.Images.Media.DISPLAY_NAME,
                    fileName
            );

            values.put(
                    MediaStore.Images.Media.MIME_TYPE,
                    "image/jpeg"
            );

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {

                values.put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        android.os.Environment.DIRECTORY_PICTURES
                                + "/Image Compressor"
                );

                values.put(
                        MediaStore.Images.Media.IS_PENDING,
                        1
                );
            } else {

                File picturesDirectory =
                        android.os.Environment.getExternalStoragePublicDirectory(
                                android.os.Environment.DIRECTORY_PICTURES
                        );

                File albumDirectory = new File(
                        picturesDirectory,
                        "Image Compressor"
                );

                if (!albumDirectory.exists() &&
                        !albumDirectory.mkdirs()) {
                    throw new Exception("Unable to create album");
                }

                File destination = new File(
                        albumDirectory,
                        fileName
                );

                values.put(
                        MediaStore.Images.Media.DATA,
                        destination.getAbsolutePath()
                );
            }

            Uri imageUri = getContentResolver().insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    values
            );

            if (imageUri == null) {
                throw new Exception("Unable to create gallery entry");
            }

            try (
                    FileInputStream input =
                            new FileInputStream(compressedFile);

                    OutputStream output =
                            getContentResolver().openOutputStream(imageUri)
            ) {

                if (output == null) {
                    throw new Exception("Unable to save image");
                }

                byte[] buffer = new byte[8192];

                int length;

                while ((length = input.read(buffer)) > 0) {
                    output.write(buffer, 0, length);
                }

                output.flush();
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {

                ContentValues updateValues = new ContentValues();

                updateValues.put(
                        MediaStore.Images.Media.IS_PENDING,
                        0
                );

                getContentResolver().update(
                        imageUri,
                        updateValues,
                        null,
                        null
                );
            }

            Toast.makeText(
                    this,
                    R.string.strImageSaved,
                    Toast.LENGTH_LONG
            ).show();

        } catch (Exception e) {

            e.printStackTrace();

            Toast.makeText(
                    this,
                    "Unable to save image: " + e.getMessage(),
                    Toast.LENGTH_LONG
            ).show();
        }
    }


    // Loading state

    private void setLoading(boolean loading) {

        progressBar.setVisibility(
                loading ? View.VISIBLE : View.GONE
        );

        btnCompress.setEnabled(!loading);
        btnChoose.setEnabled(!loading);
        sliderQuality.setEnabled(!loading);

        btnCompress.setText(
                loading ? "Compressing..." : "Compress Image"
        );
    }


    // Format file size

    private String formatFileSize(long bytes) {

        if (bytes < 1024) {
            return bytes + " B";
        }

        if (bytes < 1024 * 1024) {

            return String.format(
                    Locale.getDefault(),
                    "%.1f KB",
                    bytes / 1024.0
            );
        }

        return String.format(
                Locale.getDefault(),
                "%.2f MB",
                bytes / (1024.0 * 1024.0)
        );
    }


    @Override
    protected void onDestroy() {

        if (executorService != null) {
            executorService.shutdownNow();
        }

        super.onDestroy();
    }
}
