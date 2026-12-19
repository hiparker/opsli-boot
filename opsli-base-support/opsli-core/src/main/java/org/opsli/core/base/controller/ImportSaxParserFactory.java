package org.opsli.core.base.controller;

import org.xml.sax.*;
import org.xml.sax.helpers.AttributesImpl;
import org.xml.sax.helpers.XMLFilterImpl;

import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;

/**
 * EasyExcel 4.0.3 在创建单元格时不识别 OOXML 的 t="d"。
 * 仅在智能导入的 SAX 流中让它按直接字符串读取，日期解析留给字段校验。
 */
public final class ImportSaxParserFactory extends SAXParserFactory {
    private final SAXParserFactory delegate = SAXParserFactory.newDefaultInstance();

    @Override
    public void setFeature(String name, boolean value)
            throws ParserConfigurationException, SAXNotRecognizedException, SAXNotSupportedException {
        delegate.setFeature(name, value);
    }

    @Override
    public boolean getFeature(String name)
            throws ParserConfigurationException, SAXNotRecognizedException, SAXNotSupportedException {
        return delegate.getFeature(name);
    }

    @Override
    public SAXParser newSAXParser() throws ParserConfigurationException, SAXException {
        delegate.setNamespaceAware(isNamespaceAware());
        delegate.setValidating(isValidating());
        SAXParser parser = delegate.newSAXParser();
        XMLReader reader = new XMLFilterImpl(parser.getXMLReader()) {
            @Override
            public void startElement(String uri, String local, String name, Attributes attributes) throws SAXException {
                if ("d".equals(attributes.getValue("t"))
                        && ("c".equals(local) || "c".equals(name) || name.endsWith(":c"))) {
                    var cell = new AttributesImpl(attributes);
                    cell.setValue(cell.getIndex("t"), "str");
                    attributes = cell;
                }
                super.startElement(uri, local, name, attributes);
            }
        };
        return new SAXParser() {
            @Override public XMLReader getXMLReader() { return reader; }
            @Override public boolean isNamespaceAware() { return parser.isNamespaceAware(); }
            @Override public boolean isValidating() { return parser.isValidating(); }
            @SuppressWarnings("deprecation")
            @Override public Parser getParser() throws SAXException { return parser.getParser(); }
            @Override public Object getProperty(String name) throws SAXNotRecognizedException, SAXNotSupportedException {
                return parser.getProperty(name);
            }
            @Override public void setProperty(String name, Object value)
                    throws SAXNotRecognizedException, SAXNotSupportedException {
                parser.setProperty(name, value);
            }
        };
    }
}
