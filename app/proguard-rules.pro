# PDFBox optionally supports JPEG 2000 through this external decoder. PDFs without that
# optional image type work without it; the parser already reports unsupported images.
-dontwarn com.gemalto.jp2.JP2Decoder
