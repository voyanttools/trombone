package org.voyanttools.trombone.input.index;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.StringField;
import org.junit.Test;
import org.voyanttools.trombone.lucene.search.FieldPrefixAwareSimpleQueryParser;
import org.voyanttools.trombone.model.Corpus;
import org.voyanttools.trombone.model.CorpusTerm;
import org.voyanttools.trombone.model.DocumentToken;
import org.voyanttools.trombone.model.TokenType;
import org.voyanttools.trombone.storage.Storage;
import org.voyanttools.trombone.tool.corpus.CorpusManager;
import org.voyanttools.trombone.tool.corpus.CorpusTerms;
import org.voyanttools.trombone.tool.corpus.DocumentTokens;
import org.voyanttools.trombone.util.FlexibleParameters;
import org.voyanttools.trombone.util.TestHelper;

/**
 * The same word can be written with precomposed letters (NFC) or with letters followed by combining marks (NFD).
 */
public class UnicodeNormalizationTest {

	private static final String[] WORDS = {"\u00d2g\u00fan", "\u1eccba", "Eg\u00fang\u00fan", "Vi\u1ec7t", "\u03bb\u03cc\u03b3\u03bf\u03c2", "caf\u00e9"};

	@Test
	public void testTerms() throws IOException {
		for (Storage storage : TestHelper.getDefaultTestStorages()) {
			StringBuilder text = new StringBuilder();
			for (String word : WORDS) {
				text.append(word).append(" <b>and</b> ").append(nfd(word)).append(" &amp; ");
			}
			Corpus corpus = getCorpus(storage, text+"cafe&#769;");

			for (String word : WORDS) {
				String term = word.toLowerCase();
				int expected = word.startsWith("caf") ? 3 : 2;
				// whichever way the search is typed, including as the start of a word
				for (String query : new String[] {term, nfd(term), nfd(term)+"*"}) {
					List<CorpusTerm> terms = getTerms(storage, corpus, "query="+query);
					assertEquals(query, 1, terms.size());
					assertEquals(query, expected, terms.get(0).getRawFrequency());
				}
			}

			assertEquals(1, getTerms(storage, corpus, "query=\""+nfd("caf\u00e9")+" caf\u00e9\"").get(0).getRawFrequency());

			List<CorpusTerm> terms = getTerms(storage, corpus);
			assertEquals(WORDS.length+1, terms.size()); // and "and"
			for (CorpusTerm term : terms) {
				assertTrue(term.getTerm(), Normalizer.isNormalized(term.getTerm(), Normalizer.Form.NFC));
			}
			
			// stopwords in either form
			assertEquals(WORDS.length-1, getTerms(storage, corpus, "stopList="+nfd(WORDS[0].toLowerCase())+","+WORDS[1].toLowerCase()).size());
		}
	}

	@Test
	public void testOffsets() throws IOException {
		for (Storage storage : TestHelper.getDefaultTestStorages()) {
			StringBuilder text = new StringBuilder();
			StringBuilder expected = new StringBuilder();
			for (int i=0; i<500; i++) { // long enough to go over the buffers of the filters
				String word = WORDS[i%WORDS.length];
				word = i%3==0 ? word : nfd(word);
				text.append(i%5==0 ? "<i>"+word+"</i>" : word).append(i%7==0 ? " &amp; " : ", ");
				expected.append(word).append(" ");
			}
			Corpus corpus = getCorpus(storage, text.toString());
			DocumentTokens documentTokens = new DocumentTokens(storage, new FlexibleParameters(new String[] {"corpus="+corpus.getId(), "limit=1000", "noOthers=true"}));
			documentTokens.run();
			// the text is shown as it was provided
			assertEquals(expected.toString().trim(), documentTokens.getDocumentTokens().stream()
				.filter(token -> token.getTokenType()==TokenType.lexical).map(DocumentToken::getTerm).collect(Collectors.joining(" ")));
		}
	}

	@Test
	public void testExistingIndexes() throws IOException {
		String word = nfd("\u00f2g\u00fan");
		for (String version : new String[] {"6.2.1-4", "6.2.1-5"}) {
			Storage storage = TestHelper.getDefaultTestStorage();
			Document document = new Document();
			document.add(new StringField("version", version, Field.Store.YES));
			storage.getLuceneManager().addDocument("test", document);
			FieldPrefixAwareSimpleQueryParser parser = new FieldPrefixAwareSimpleQueryParser(storage.getLuceneManager().getDirectoryReader("test"), storage.getLuceneManager().getAnalyzer("test"));
			// indexes created before version 5 have the text as it was provided, so the search should be too
			assertEquals("lexical:"+(version.endsWith("4") ? word : "\u00f2g\u00fan"), parser.parse(word).toString());
			storage.destroy();
		}
	}

	private String nfd(String string) {
		return Normalizer.normalize(string, Normalizer.Form.NFD);
	}

	private Corpus getCorpus(Storage storage, String text) throws IOException {
		return CorpusManager.getCorpus(storage, new FlexibleParameters(new String[] {"string=<html><body><p>"+text+"</p></body></html>", "inputFormat=HTML"}));
	}

	private List<CorpusTerm> getTerms(Storage storage, Corpus corpus, String... params) throws IOException {
		FlexibleParameters parameters = new FlexibleParameters(params);
		parameters.setParameter("corpus", corpus.getId());
		CorpusTerms corpusTerms = new CorpusTerms(storage, parameters);
		corpusTerms.run();
		List<CorpusTerm> terms = new ArrayList<CorpusTerm>();
		for (CorpusTerm term : corpusTerms) {terms.add(term);}
		return terms;
	}

}
