/*******************************************************************************
 * Trombone is a flexible text processing and analysis library used
 * primarily by Voyant Tools (voyant-tools.org).
 * 
 * Copyright (©) Stéfan Sinclair & Geoffrey Rockwell
 * 
 * This file is part of Trombone.
 * 
 * Trombone is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 * 
 * Trombone is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 * 
 * You should have received a copy of the GNU General Public License
 * along with Trombone.  If not, see <http://www.gnu.org/licenses/>.
 ******************************************************************************/
package org.voyanttools.trombone.input.extract;

import static org.junit.Assert.*;

import java.io.IOException;

import org.apache.commons.io.IOUtils;
import org.junit.Test;
import org.voyanttools.trombone.input.source.StringInputSource;
import org.voyanttools.trombone.model.Corpus;
import org.voyanttools.trombone.model.CorpusAccess;
import org.voyanttools.trombone.model.StoredDocumentSource;
import org.voyanttools.trombone.model.TokenType;
import org.voyanttools.trombone.storage.Storage;
import org.voyanttools.trombone.storage.StoredDocumentSourceStorage;
import org.voyanttools.trombone.tool.build.RealCorpusCreator;
import org.voyanttools.trombone.util.FlexibleParameters;
import org.voyanttools.trombone.util.TestHelper;

/**
 * The same document extracted with the same options should be stored once,
 * and extracted again when an option that changes the result is different.
 */
public class ExtractionIdTest {

	private static final String XML = "<works>"
			+ "<work><title>One</title><author>Ann</author><note>first note é</note><text>the first text of the two</text></work>"
			+ "<work><title>Two</title><author>Ben</author><note>second note</note><text>the second text of the two</text></work></works>";

	private static final String JSON = "{\"title\":\"One\",\"author\":\"Ann\",\"note\":\"the note é of this document\",\"text\":\"the text of this document\"}";

	private static final String[] XML_OPTIONS = {"inputFormat=xml", "xmlContentXpath=//text", "xmlTitleXpath=//title"};

	private static final String[] JSON_OPTIONS = {"inputFormat=json", "jsonContentPointer=/text", "jsonTitlePointer=/title"};

	@Test
	public void testXml() throws IOException {
		String[] changes = {"xmlContentXpath=//note", "xmlTitleXpath=//author", "xmlAuthorXpath=//author",
				"xmlExtraMetadataXpath=Note=//note", "language=fr", "encoding=ISO-8859-1"};
		String xml = XML.substring("<works>".length(), XML.indexOf("</work>")+"</work>".length());
		for (Storage storage : TestHelper.getDefaultTestStorages()) {
			check(storage, xml, XML_OPTIONS, changes, "first text", "first note");
			storage.destroy();
		}
	}

	@Test
	public void testJson() throws IOException {
		String[] changes = {"jsonContentPointer=/note", "jsonTitlePointer=/author", "jsonAuthorPointer=/author",
				"jsonExtraMetadataXpath=Note=/note", "language=fr", "encoding=UTF-16"};
		for (Storage storage : TestHelper.getDefaultTestStorages()) {
			check(storage, JSON, JSON_OPTIONS, changes, "the text", "the note");
			storage.destroy();
		}
	}

	private void check(Storage storage, String string, String[] options, String[] changes, String text, String note) throws IOException {
		StoredDocumentSource first = extract(storage, string, options);
		StoredDocumentSource again = extract(storage, string, options);
		assertEquals("same document, same options", first.getId(), again.getId());
		assertEquals("One", again.getMetadata().getTitle());
		assertTrue(getContents(storage, again).contains(text));
		for (String change : changes) {
			StoredDocumentSource changed = extract(storage, string, options, change);
			assertNotEquals(change, first.getId(), changed.getId());
		}
		assertTrue(getContents(storage, extract(storage, string, options, changes[0])).contains(note));
		assertEquals("Ann", extract(storage, string, options, changes[1]).getMetadata().getTitle());
		assertEquals("fr", extract(storage, string, options, "language=fr").getMetadata().getLanguageCode());
	}

	@Test
	public void testCorpus() throws IOException {
		for (Storage storage : TestHelper.getDefaultTestStorages()) {
			String xmlId = create(storage, XML, XML_OPTIONS, "xmlDocumentsXpath=//work");
			assertEquals(xmlId, create(storage, XML, XML_OPTIONS, "xmlDocumentsXpath=//work"));
			assertEquals(2, storage.getCorpusStorage().getCorpus(xmlId).size());
			assertNotEquals(xmlId, create(storage, XML, XML_OPTIONS, "xmlDocumentsXpath=//work", "xmlAuthorXpath=//author"));
			String jsonId = create(storage, JSON, JSON_OPTIONS);
			assertEquals(jsonId, create(storage, JSON, JSON_OPTIONS));
			storage.destroy();
		}
	}

	@Test
	public void testPasswords() throws IOException {
		String[] passwords = {"accessPassword=access", "adminPassword=admin"};
		for (Storage storage : TestHelper.getDefaultTestStorages()) {
			for (String[] options : new String[][]{XML_OPTIONS, {}}) {
				String string = options.length==0 ? "some plain text" : XML;
				String openId = create(storage, string, options);
				for (String[] protection : new String[][]{{passwords[0]}, {passwords[1]}, passwords}) {
					String id = create(storage, string, options, protection);
					assertNotEquals(openId, id);
					Corpus corpus = storage.getCorpusStorage().getCorpus(id);
					assertEquals(storage.getCorpusStorage().getCorpus(openId).getTokensCount(TokenType.lexical), corpus.getTokensCount(TokenType.lexical));
					for (String password : protection) {
						CorpusAccess access = password.startsWith("admin") ? CorpusAccess.ADMIN : CorpusAccess.ACCESS;
						assertArrayEquals(new String[]{password.substring(password.indexOf('=')+1)}, corpus.getCorpusMetadata().getAccessPasswords(access));
					}
				}
				// the open corpus is still there, still open, and is still the one found without a password
				assertEquals(openId, create(storage, string, options));
				assertEquals(0, storage.getCorpusStorage().getCorpus(openId).getCorpusMetadata().getAccessPasswords(CorpusAccess.ACCESS).length);
			}
			storage.destroy();
		}
	}

	private FlexibleParameters getParameters(String[] options, String... changes) {
		FlexibleParameters parameters = new FlexibleParameters(options);
		for (String change : changes) {
			int pos = change.indexOf('=');
			parameters.setParameter(change.substring(0, pos), change.substring(pos+1));
		}
		return parameters;
	}

	private StoredDocumentSource extract(Storage storage, String string, String[] options, String... changes) throws IOException {
		StoredDocumentSourceStorage sources = storage.getStoredDocumentSourceStorage();
		StoredDocumentSource source = sources.getStoredDocumentSource(new StringInputSource(string));
		return new StoredDocumentSourceExtractor(sources, getParameters(options, changes)).getExtractedStoredDocumentSource(source);
	}

	private String getContents(Storage storage, StoredDocumentSource source) throws IOException {
		return IOUtils.toString(storage.getStoredDocumentSourceStorage().getStoredDocumentSourceInputStream(source.getId()), "UTF-8");
	}

	private String create(Storage storage, String string, String[] options, String... changes) throws IOException {
		FlexibleParameters parameters = getParameters(options, changes);
		parameters.setParameter("string", string);
		RealCorpusCreator creator = new RealCorpusCreator(storage, parameters);
		creator.run();
		return creator.getStoredId();
	}
}
