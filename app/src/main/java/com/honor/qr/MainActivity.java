package com.honor.qr;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.RadioGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.print.PrintHelper;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.ads.MobileAds;

import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanner;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import android.Manifest;
import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import androidx.core.content.ContextCompat;


public class MainActivity extends AppCompatActivity {

    private EditText etInputText;
    private ImageView ivPreviewSheet;
    private RadioGroup rgPaperSize;
    private Bitmap currentSheetBitmap;
    private boolean isUpdatingText = false;

    private final ActivityResultLauncher<String> pickQrImageLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), this::processQrFromImage);

    private final ActivityResultLauncher<String> pickPaperImageLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), this::processTextFromPaper);

    private final ActivityResultLauncher<Void> takePaperPhotoLauncher =
            registerForActivityResult(new ActivityResultContracts.TakePicturePreview(), this::processTextFromBitmap);

    private final ActivityResultLauncher<String> requestCameraPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), isGranted -> {
                if (isGranted) {
                    takePaperPhotoLauncher.launch(null);
                } else {
                    Toast.makeText(this, "يجب السماح بصلاحية الكاميرا لتصوير الورقة!", Toast.LENGTH_LONG).show();
                }
            });


      @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        etInputText = findViewById(R.id.etInputText);
        ivPreviewSheet = findViewById(R.id.ivPreviewSheet);
        rgPaperSize = findViewById(R.id.rgPaperSize);

        Button btnScanQr = findViewById(R.id.btnScanQr);
        Button btnScanImg = findViewById(R.id.btnScanImg);
        Button btnScanPaper = findViewById(R.id.btnScanPaper);
        Button btnPrint = findViewById(R.id.btnPrint);

        etInputText.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int before, int count, int after) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (isUpdatingText) return;
                enforceNineLinesAndGenerate(s.toString());
            }
        });

        rgPaperSize.setOnCheckedChangeListener((group, checkedId) -> generatePreviewSheet(etInputText.getText().toString()));

        btnScanQr.setOnClickListener(v -> {
            GmsBarcodeScanner scanner = GmsBarcodeScanning.getClient(this);
            scanner.startScan()
                    .addOnSuccessListener(barcode -> {
                        String rawValue = barcode.getRawValue();
                        if (rawValue != null) {
                            enforceNineLinesAndGenerate(rawValue);
                            Toast.makeText(this, "تم مسح الرمز وتجهيز الورقة!", Toast.LENGTH_SHORT).show();
                        }
                    })
                    .addOnFailureListener(e -> Toast.makeText(this, "تعذر المسح: " + e.getMessage(), Toast.LENGTH_SHORT).show());
        });

        btnScanImg.setOnClickListener(v -> pickQrImageLauncher.launch("image/*"));

        btnScanPaper.setOnClickListener(v -> {
            new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle("مصدر الورقة المكتوبة")
                    .setMessage("اختر طريقة التقاط النص (حد أقصى 9 أسطر):")
                    .setPositiveButton("📷 تصوير بالكاميرا", (dialog, which) -> {
                        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                            takePaperPhotoLauncher.launch(null);
                        } else {
                            requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA);
                        }
                    })
                    .setNegativeButton("🖼️ اختيار من الاستوديو", (dialog, which) -> pickPaperImageLauncher.launch("image/*"))
                    .show();
        });

        // تشغيل حركة إضاءة النيون الأرجواني حول الأزرار الذهبية
        startNeonPulseAnimation(btnScanQr, btnScanImg, btnScanPaper, btnPrint);

        btnPrint.setOnClickListener(v -> printCurrentSheet());

        generatePreviewSheet(etInputText.getText().toString());
        // تهيئة وتشغيل إعلانات AdMob بأمان تام دون إغلاق التطبيق عند أي خطأ
        try {
            MobileAds.initialize(this, initializationStatus -> {});
            AdView adView = findViewById(R.id.adView);
            if (adView != null) {
                AdRequest adRequest = new AdRequest.Builder().build();
                adView.loadAd(adRequest);
            }
        } catch (Exception e) {
            // تجاهل أي خطأ إعلاني لضمان استمرار عمل التطبيق بسلاسة
        }

    }

      private void enforceNineLinesAndGenerate(String input) {
        String[] lines = input.split("\\r?\\n");
        if (lines.length > 9) {
            Toast.makeText(this, "الحد الأقصى 9 أسطر فقط! تم اقتصاص الزيادة.", Toast.LENGTH_SHORT).show();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 9; i++) {
                sb.append(lines[i]);
                if (i < 8) sb.append("\n");
            }
            input = sb.toString();
            isUpdatingText = true;
            etInputText.setText(input);
            etInputText.setSelection(input.length());
            isUpdatingText = false;
        } else if (!etInputText.getText().toString().equals(input)) {
            isUpdatingText = true;
            etInputText.setText(input);
            isUpdatingText = false;
        }
        generatePreviewSheet(input);
    }

    private void generatePreviewSheet(String data) {
        data = data.trim();
        if (data.isEmpty()) {
            ivPreviewSheet.setImageBitmap(null);
            currentSheetBitmap = null;
            return;
        }

        int sheetW = 800, sheetH = 1100, qrSize = 450, fontSize = 28;
        int checkedId = rgPaperSize.getCheckedRadioButtonId();
        if (checkedId == R.id.rb80mm) {
            sheetW = 550; sheetH = 780; qrSize = 360; fontSize = 24;
        } else if (checkedId == R.id.rb58mm) {
            sheetW = 380; sheetH = 560; qrSize = 250; fontSize = 18;
        }

        try {
            Map<EncodeHintType, Object> hints = new HashMap<>();
            hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
            hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.H);
            hints.put(EncodeHintType.MARGIN, 1);

            BitMatrix bitMatrix = new QRCodeWriter().encode(data, BarcodeFormat.QR_CODE, qrSize, qrSize, hints);
            Bitmap qrBitmap = Bitmap.createBitmap(qrSize, qrSize, Bitmap.Config.RGB_565);
            for (int x = 0; x < qrSize; x++) {
                for (int y = 0; y < qrSize; y++) {
                    qrBitmap.setPixel(x, y, bitMatrix.get(x, y) ? Color.BLACK : Color.WHITE);
                }
            }

            Bitmap sheet = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(sheet);
            canvas.drawColor(Color.WHITE);

            int qrX = (sheetW - qrSize) / 2;
            int qrY = 40;
            canvas.drawBitmap(qrBitmap, qrX, qrY, null);

            Paint linePaint = new Paint();
            linePaint.setColor(Color.BLACK);
            linePaint.setStrokeWidth(3f);
            int lineY = qrY + qrSize + 25;
            canvas.drawLine(30, lineY, sheetW - 30, lineY, linePaint);

            Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            textPaint.setColor(Color.BLACK);
            textPaint.setTextSize(fontSize);
            textPaint.setTextAlign(Paint.Align.CENTER);

            int textY = lineY + 35;
            String[] lines = data.split("\\r?\\n");
            for (String line : lines) {
                canvas.drawText(line, sheetW / 2f, textY, textPaint);
                textY += fontSize + 12;
            }

            currentSheetBitmap = sheet;
            ivPreviewSheet.setImageBitmap(sheet);

        } catch (Exception e) {
            Toast.makeText(this, "خطأ في توليد الرمز", Toast.LENGTH_SHORT).show();
        }
    }
    private void processQrFromImage(Uri uri) {
        if (uri == null) return;
        try {
            InputImage image = InputImage.fromFilePath(this, uri);
            BarcodeScanner scanner = BarcodeScanning.getClient();
            scanner.process(image)
                    .addOnSuccessListener(barcodes -> {
                        if (!barcodes.isEmpty() && barcodes.get(0).getRawValue() != null) {
                            enforceNineLinesAndGenerate(barcodes.get(0).getRawValue());
                            Toast.makeText(this, "تم استخراج البيانات من الصورة!", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(this, "لم يتم العثور على رمز QR في الصورة", Toast.LENGTH_SHORT).show();
                        }
                    });
        } catch (Exception e) {
            Toast.makeText(this, "خطأ في قراءة الصورة", Toast.LENGTH_SHORT).show();
        }
    }

    private void processTextFromPaper(Uri uri) {
        if (uri == null) return;
        try {
            InputImage image = InputImage.fromFilePath(this, uri);
            runOcrOnInputImage(image);
        } catch (Exception e) {
            Toast.makeText(this, "تعذر فتح الصورة", Toast.LENGTH_SHORT).show();
        }
    }

    private void processTextFromBitmap(Bitmap bitmap) {
        if (bitmap == null) return;
        InputImage image = InputImage.fromBitmap(bitmap, 0);
        runOcrOnInputImage(image);
    }

    private void runOcrOnInputImage(InputImage image) {
        TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        recognizer.process(image)
                .addOnSuccessListener(visionText -> {
                    List<String> extractedLines = new ArrayList<>();
                    for (Text.TextBlock block : visionText.getTextBlocks()) {
                        for (Text.Line line : block.getLines()) {
                            String txt = line.getText().trim();
                            if (!txt.isEmpty()) {
                                extractedLines.add(txt);
                            }
                            if (extractedLines.size() == 9) break;
                        }
                        if (extractedLines.size() == 9) break;
                    }

                    if (extractedLines.isEmpty()) {
                        Toast.makeText(this, "لم يتم التعرف على نص واضح في الورقة", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    StringBuilder finalText = new StringBuilder();
                    for (int i = 0; i < extractedLines.size(); i++) {
                        finalText.append(extractedLines.get(i));
                        if (i < extractedLines.size() - 1) finalText.append("\n");
                    }

                    enforceNineLinesAndGenerate(finalText.toString());
                    Toast.makeText(this, "تم استخراج النص (" + extractedLines.size() + " أسطر) وتحويله لـ QR!", Toast.LENGTH_SHORT).show();
                })
                .addOnFailureListener(e -> Toast.makeText(this, "فشل قراءة الورقة: " + e.getMessage(), Toast.LENGTH_SHORT).show());
    }

    private void printCurrentSheet() {
        if (currentSheetBitmap == null) {
            Toast.makeText(this, "لا توجد ورقة جاهزة للطباعة!", Toast.LENGTH_SHORT).show();
            return;
        }
        PrintHelper printHelper = new PrintHelper(this);
        printHelper.setScaleMode(PrintHelper.SCALE_MODE_FIT);
        printHelper.printBitmap("QR_HONOR_Print", currentSheetBitmap);
    }

        private void startNeonPulseAnimation(Button... buttons) {
        ValueAnimator colorAnim = ValueAnimator.ofObject(
                new ArgbEvaluator(),
                Color.parseColor("#7B1FA2"), // أرجواني داكن متوهج
                Color.parseColor("#E040FB"), // نيون أرجواني ساطع
                Color.parseColor("#EA80FC")  // وميض نيون فاتح
        );
        colorAnim.setDuration(1400);
        colorAnim.setRepeatMode(ValueAnimator.REVERSE);
        colorAnim.setRepeatCount(ValueAnimator.INFINITE);
        colorAnim.addUpdateListener(animator -> {
            int animatedColor = (int) animator.getAnimatedValue();
            for (Button btn : buttons) {
                if (btn != null && btn.getBackground() instanceof GradientDrawable) {
                    GradientDrawable drawable = (GradientDrawable) btn.getBackground().mutate();
                    drawable.setStroke(7, animatedColor);
                }
            }
        });
        colorAnim.start();
    }

}
