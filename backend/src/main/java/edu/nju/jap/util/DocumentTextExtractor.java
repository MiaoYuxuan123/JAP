package edu.nju.jap.util;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.BodyElementType;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 从上传文件中提取全部纯文本，不做段落截取或内容改写。
 * 支持格式：TXT、PDF、DOCX。旧版 .doc 格式不支持，请转换为 .docx 后上传。
 */
public final class DocumentTextExtractor {

    private DocumentTextExtractor() {
    }

    public record ParsedDocument(String title, String type, String content) {
    }

    public static ParsedDocument parse(MultipartFile file) throws IOException {
        String filename = file.getOriginalFilename();
        if (filename == null || filename.isBlank()) {
            throw new IllegalArgumentException("文件名为空");
        }
        String ext = extension(filename);
        String content = switch (ext) {
            case "txt" -> readText(file);
            case "pdf" -> readPdf(file);
            case "docx" -> readDocx(file);
            case "doc" -> throw new IllegalArgumentException(
                    "不支持旧版 .doc 格式，请用 Word 将文件另存为 .docx 后上传");
            default -> throw new IllegalArgumentException(
                    "不支持的文件类型 ." + ext + "，请上传 PDF、Word(.docx) 或 TXT");
        };
        if (content.isBlank()) {
            throw new IllegalArgumentException("未能提取到文本，可能是扫描件 PDF 或空文件");
        }
        String title = stripExtension(filename);
        return new ParsedDocument(title, inferType(filename, content), content);
    }

    private static String readText(MultipartFile file) throws IOException {
        byte[] bytes = file.getBytes();
        String utf8 = new String(bytes, StandardCharsets.UTF_8);
        if (!utf8.contains("\uFFFD")) {
            return preserveLineEndings(utf8);
        }
        return preserveLineEndings(new String(bytes, Charset.forName("GBK")));
    }

    private static String readPdf(MultipartFile file) throws IOException {
        try (InputStream in = file.getInputStream(); PDDocument document = PDDocument.load(in)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            stripper.setShouldSeparateByBeads(true);
            return preserveLineEndings(stripper.getText(document));
        }
    }

    private static String readDocx(MultipartFile file) throws IOException {
        try (InputStream in = file.getInputStream(); XWPFDocument document = new XWPFDocument(in);
             XWPFWordExtractor extractor = new XWPFWordExtractor(document)) {
            String structured = extractDocxStructure(document);
            return preserveLineEndings(structured.isBlank() ? extractor.getText() : structured);
        }
    }

    public static String normalizeLineEndings(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        return text.replace("\uFEFF", "").replace("\r\n", "\n").replace('\r', '\n');
    }

    private static String preserveLineEndings(String text) {
        return normalizeLineEndings(text);
    }

    private static String inferType(String filename, String text) {
        String probe = filename + " " + text.substring(0, Math.min(800, text.length()));
        if (probe.contains("裁定书")) {
            return "民事裁定书";
        }
        if (probe.contains("判决书")) {
            return "民事判决书";
        }
        return "上传文件";
    }

    private static String extension(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String stripExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot > 0 ? filename.substring(0, dot) : filename;
    }

    public static List<ParsedDocument> parseZip(MultipartFile zipFile) throws IOException {
        List<ParsedDocument> results = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        byte[] zipBytes = zipFile.getBytes();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                if (entry.isDirectory()) continue;
                String ext = extension(name);
                if (!ext.equals("txt") && !ext.equals("pdf") && !ext.equals("docx")) continue;
                try {
                    byte[] entryBytes = zis.readAllBytes();
                    String content = switch (ext) {
                        case "txt" -> parseTextBytes(entryBytes);
                        case "pdf" -> parsePdfBytes(entryBytes);
                        case "docx" -> parseDocxBytes(entryBytes);
                        default -> throw new IllegalArgumentException("不支持的文件类型");
                    };
                    if (content.isBlank()) {
                        errors.add(name + ": 未能提取文本");
                        continue;
                    }
                    String title = stripExtension(new java.io.File(name).getName());
                    results.add(new ParsedDocument(title, inferType(name, content), content));
                } catch (Exception ex) {
                    errors.add(name + ": " + ex.getMessage());
                }
            }
        }
        return results;
    }

    private static String parseTextBytes(byte[] bytes) {
        String utf8 = new String(bytes, StandardCharsets.UTF_8);
        if (!utf8.contains("\uFFFD")) return preserveLineEndings(utf8);
        return preserveLineEndings(new String(bytes, Charset.forName("GBK")));
    }

    private static String parsePdfBytes(byte[] bytes) throws IOException {
        try (PDDocument document = PDDocument.load(bytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return preserveLineEndings(stripper.getText(document));
        }
    }

    private static String parseDocxBytes(byte[] bytes) throws IOException {
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(bytes));
             XWPFWordExtractor extractor = new XWPFWordExtractor(document)) {
            String structured = extractDocxStructure(document);
            return preserveLineEndings(structured.isBlank() ? extractor.getText() : structured);
        }
    }

    private static String extractDocxStructure(XWPFDocument document) {
        StringBuilder out = new StringBuilder();
        for (IBodyElement element : document.getBodyElements()) {
            if (element.getElementType() == BodyElementType.PARAGRAPH) {
                appendLine(out, paragraphText((XWPFParagraph) element));
            } else if (element.getElementType() == BodyElementType.TABLE) {
                appendTable(out, (XWPFTable) element);
            }
        }
        return out.toString();
    }

    private static void appendTable(StringBuilder out, XWPFTable table) {
        for (XWPFTableRow row : table.getRows()) {
            List<String> cells = new ArrayList<>();
            for (XWPFTableCell cell : row.getTableCells()) {
                List<String> paragraphs = new ArrayList<>();
                for (XWPFParagraph paragraph : cell.getParagraphs()) {
                    String text = paragraphText(paragraph);
                    if (!text.isBlank()) {
                        paragraphs.add(text.strip());
                    }
                }
                cells.add(String.join(" ", paragraphs));
            }
            appendLine(out, String.join("\t", cells));
        }
        appendLine(out, "");
    }

    private static void appendLine(StringBuilder out, String text) {
        if (!out.isEmpty()) {
            out.append('\n');
        }
        out.append(text == null ? "" : text);
    }

    private static String paragraphText(XWPFParagraph paragraph) {
        StringBuilder text = new StringBuilder();
        int spaces = indentationSpaces(paragraph);
        if (spaces > 0) {
            text.append(" ".repeat(spaces));
        }
        for (XWPFRun run : paragraph.getRuns()) {
            String value = run.text();
            if (value == null || value.isEmpty()) {
                value = run.getText(0);
            }
            if (value != null) {
                text.append(value);
            }
        }
        if (text.toString().isBlank()) {
            String fallback = paragraph.getText();
            if (fallback != null && !fallback.isBlank()) {
                return " ".repeat(spaces) + fallback;
            }
        }
        return text.toString();
    }

    private static int indentationSpaces(XWPFParagraph paragraph) {
        int firstLine = paragraph.getIndentationFirstLine();
        int left = paragraph.getIndentationLeft();
        int twips = firstLine > 0 ? firstLine : Math.max(left, 0);
        if (twips <= 0) {
            return 0;
        }
        return Math.min(12, Math.max(1, Math.round(twips / 240f)));
    }
}
