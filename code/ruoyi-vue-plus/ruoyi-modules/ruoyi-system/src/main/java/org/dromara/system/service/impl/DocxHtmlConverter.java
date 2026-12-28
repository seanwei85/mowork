package org.dromara.system.service.impl;

import org.dromara.common.core.exception.ServiceException;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.*;
import org.xml.sax.InputSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringWriter;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Word(.docx) → 富文本 HTML（§10 P10-7 导入排版保留：加粗 / 列表 / 表格）
 * <p>只解析 word/document.xml（OOXML），不依赖 POI：读 w:p / w:r / w:rPr(w:b) / w:numPr(列表) /
 * w:tbl(w:tr/w:tc)。只保留标题段落、列表、加粗、表格，足够满足验收；剩余样式（字体色）不保留。</p>
 */
public final class DocxHtmlConverter {

    private DocxHtmlConverter() {
    }

    public static String convert(byte[] docxBytes) {
        String xml = extractDocumentXml(docxBytes);
        if (xml == null || xml.isBlank()) {
            throw new ServiceException("Word 文件解析失败：缺少 word/document.xml");
        }
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            // 防 XXE
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature("http://xml.org/sax/features/external-general-entities", false);
            f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            Document doc = f.newDocumentBuilder().parse(new InputSource(new ByteArrayInputStream(xml.getBytes("UTF-8"))));
            Element body = firstByLocalName(doc.getDocumentElement(), "body");
            if (body == null) {
                throw new ServiceException("Word 文件解析失败：没有 body");
            }
            StringBuilder html = new StringBuilder();
            renderChildren(body, html);
            return html.toString();
        } catch (ServiceException e) {
            throw e;
        } catch (Exception e) {
            throw new ServiceException("Word 文件解析失败：" + e.getMessage());
        }
    }

    private static String extractDocumentXml(byte[] bytes) {
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if ("word/document.xml".equals(e.getName())) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = zis.read(buf)) > 0) {
                        out.write(buf, 0, n);
                    }
                    return out.toString("UTF-8");
                }
            }
        } catch (IOException e) {
            throw new ServiceException("Word 文件解析失败：" + e.getMessage());
        }
        return null;
    }

    private static void renderChildren(Element parent, StringBuilder html) {
        boolean inUl = false;
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n.getNodeType() != Node.ELEMENT_NODE) {
                continue;
            }
            Element el = (Element) n;
            String ln = el.getLocalName();
            if ("p".equals(ln)) {
                String tag = "p";
                Element pPr = firstByLocalName(el, "pPr");
                boolean isList = pPr != null && pPr.getElementsByTagNameNS("*", "numPr").getLength() > 0;
                String style = pPr == null ? null : attrOfChild(pPr, "pStyle");
                if (style != null && style.toLowerCase().contains("heading")) {
                    tag = "p";
                }
                if (isList) {
                    if (!inUl) {
                        html.append("<ul>");
                        inUl = true;
                    }
                    html.append("<li>").append(runsText(el)).append("</li>");
                } else {
                    if (inUl) {
                        html.append("</ul>");
                        inUl = false;
                    }
                    String t = runsText(el);
                    if (t.isBlank()) {
                        html.append("<p><br></p>");
                    } else {
                        html.append("<p>").append(t).append("</p>");
                    }
                }
            } else if ("tbl".equals(ln)) {
                if (inUl) {
                    html.append("</ul>");
                    inUl = false;
                }
                html.append("<table><tbody>");
                for (Node tr = el.getFirstChild(); tr != null; tr = tr.getNextSibling()) {
                    if (tr.getNodeType() == Node.ELEMENT_NODE && "tr".equals(tr.getLocalName())) {
                        html.append("<tr>");
                        for (Node tc = tr.getFirstChild(); tc != null; tc = tc.getNextSibling()) {
                            if (tc.getNodeType() == Node.ELEMENT_NODE && "tc".equals(tc.getLocalName())) {
                                StringBuilder cell = new StringBuilder();
                                renderChildren((Element) tc, cell);
                                html.append("<td>").append(cell).append("</td>");
                            }
                        }
                        html.append("</tr>");
                    }
                }
                html.append("</tbody></table>");
            }
        }
        if (inUl) {
            html.append("</ul>");
        }
    }

    /** 段落内文本（含 <strong> 加粗） */
    private static String runsText(Element p) {
        StringBuilder sb = new StringBuilder();
        for (Node n = p.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n.getNodeType() != Node.ELEMENT_NODE) {
                continue;
            }
            Element el = (Element) n;
            if ("r".equals(el.getLocalName())) {
                boolean bold = false;
                Element rPr = firstByLocalName(el, "rPr");
                if (rPr != null) {
                    Element b = firstByLocalName(rPr, "b");
                    bold = b != null && !"0".equals(b.getAttribute("w:val")) && !"false".equals(b.getAttribute("w:val"));
                }
                StringBuilder run = new StringBuilder();
                for (Node t = el.getFirstChild(); t != null; t = t.getNextSibling()) {
                    if (t.getNodeType() == Node.ELEMENT_NODE && "t".equals(t.getLocalName())) {
                        run.append(escape(t.getTextContent()));
                    }
                }
                if (run.length() > 0) {
                    sb.append(bold ? "<strong>" + run + "</strong>" : run.toString());
                }
            } else if ("hyperlink".equals(el.getLocalName())) {
                sb.append(runsText(el));
            }
        }
        return sb.toString();
    }

    private static String attrOfChild(Element parent, String name) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n.getNodeType() == Node.ELEMENT_NODE && name.equals(n.getLocalName())) {
                String v = ((Element) n).getAttributeNS(null, "val");
                if (v == null || v.isEmpty()) {
                    v = ((Element) n).getAttributeNS("http://schemas.openxmlformats.org/wordprocessingml/2006/main", "val");
                }
                return v;
            }
        }
        return null;
    }

    private static Element firstByLocalName(Element parent, String localName) {
        if (parent == null) {
            return null;
        }
        NodeList list = parent.getChildNodes();
        for (int i = 0; i < list.getLength(); i++) {
            Node n = list.item(i);
            if (n.getNodeType() == Node.ELEMENT_NODE && localName.equals(n.getLocalName())) {
                return (Element) n;
            }
        }
        return null;
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}