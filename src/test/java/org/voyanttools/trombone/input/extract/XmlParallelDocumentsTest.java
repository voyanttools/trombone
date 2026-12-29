package org.voyanttools.trombone.input.extract;

import static org.junit.Assert.assertEquals;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.voyanttools.trombone.input.expand.StoredDocumentSourceExpander;
import org.voyanttools.trombone.input.source.StringInputSource;
import org.voyanttools.trombone.model.DocumentFormat;
import org.voyanttools.trombone.model.DocumentMetadata;
import org.voyanttools.trombone.model.StoredDocumentSource;
import org.voyanttools.trombone.storage.StoredDocumentSourceStorage;
import org.voyanttools.trombone.storage.file.FileStorage;
import org.voyanttools.trombone.util.FlexibleParameters;

/**
 * Documents split from one XML file are extracted in parallel: each must keep all of its own words
 * and none of another document's.
 *
 * Saxon and Xalan are both on the class path, and which one TransformerFactory returns depends on the
 * order of the jars. Only Xalan's Transformer goes wrong when it is shared, so the test asks for it.
 */
public class XmlParallelDocumentsTest {

	private static final String FACTORY = "javax.xml.transform.TransformerFactory";
	private static final int SPEAKERS = 40;
	private static final int SPEECHES = 900;
	private static final int ROUNDS = 10;
	private static final Pattern WORD = Pattern.compile("word(\\d+)x");

	private String previousFactory;

	@Before
	public void useXalan() {
		previousFactory = System.getProperty(FACTORY);
		System.setProperty(FACTORY, "org.apache.xalan.processor.TransformerFactoryImpl");
	}

	@After
	public void restoreFactory() {
		if (previousFactory == null) {
			System.clearProperty(FACTORY);
		} else {
			System.setProperty(FACTORY, previousFactory);
		}
	}

	@Test
	public void testSplitDocumentsKeepTheirOwnWords() throws IOException {
		// speakers have from a few words to a few thousand, as in a play
		Random random = new Random(1);
		Map<String, Map<String, Integer>> expected = new HashMap<String, Map<String, Integer>>();
		StringBuilder xml = new StringBuilder("<play>");
		for (int speech = 0; speech < SPEECHES; speech++) {
			int speaker = speech < SPEAKERS ? speech : (int) (Math.pow(random.nextDouble(), 2) * SPEAKERS);
			int words = 1 + random.nextInt(80);
			xml.append("\n<sp n=\"s").append(speaker).append("\"><stage>aside</stage><p>");
			for (int word = 0; word < words; word++) {
				xml.append("word").append(speaker).append("x ");
			}
			xml.append("</p></sp>");
			expected.computeIfAbsent("s" + speaker, key -> new HashMap<String, Integer>()).merge("s" + speaker, words, Integer::sum);
		}
		xml.append("</play>");

		FlexibleParameters parameters = new FlexibleParameters(new String[] {"inputFormat=XML",
				"xmlDocumentsXpath=//sp", "xmlGroupByXpath=//sp/@n", "xmlTitleXpath=//sp/@n",
				"xmlContentXpath=//sp/p|//sp/text()"});

		for (int round = 0; round < ROUNDS; round++) {
			Path directory = Files.createTempDirectory("trombone-xml");
			try {
				StoredDocumentSourceStorage storage = new FileStorage(directory.toFile()).getStoredDocumentSourceStorage();
				DocumentMetadata metadata = new DocumentMetadata();
				metadata.setDocumentFormat(DocumentFormat.XML);
				StoredDocumentSource source = storage.getStoredDocumentSource(new StringInputSource("play" + round, metadata, xml.toString()));
				List<StoredDocumentSource> split = new StoredDocumentSourceExpander(storage, parameters).getExpandedStoredDocumentSources(source);

				Map<String, Map<String, Integer>> found = new HashMap<String, Map<String, Integer>>();
				for (StoredDocumentSource document : new StoredDocumentSourceExtractor(storage, parameters)
						.getExtractedStoredDocumentSources(new ArrayList<StoredDocumentSource>(split))) {
					Map<String, Integer> counts = new HashMap<String, Integer>();
					try (InputStream inputStream = storage.getStoredDocumentSourceInputStream(document.getId())) {
						Matcher matcher = WORD.matcher(IOUtils.toString(inputStream, "UTF-8"));
						while (matcher.find()) {
							counts.merge("s" + matcher.group(1), 1, Integer::sum);
						}
					}
					found.put(document.getMetadata().getTitle(), counts);
				}
				assertEquals("round " + round, expected, found);
			} finally {
				FileUtils.deleteDirectory(directory.toFile());
			}
		}
	}
}
