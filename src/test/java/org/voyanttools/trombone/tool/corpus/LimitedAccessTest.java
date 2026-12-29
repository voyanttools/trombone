package org.voyanttools.trombone.tool.corpus;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;

import org.junit.Test;
import org.voyanttools.trombone.model.Corpus;
import org.voyanttools.trombone.model.CorpusAccessException;
import org.voyanttools.trombone.model.DocumentTerm;
import org.voyanttools.trombone.storage.Storage;
import org.voyanttools.trombone.util.FlexibleParameters;
import org.voyanttools.trombone.util.TestHelper;

/**
 * With limited access, it shouldn't be possible to put a text back together from the places of its words.
 */
public class LimitedAccessTest {

	private static final int SIZE = 1000;

	@Test
	public void test() throws IOException {
		StringBuilder text = new StringBuilder();
		for (int i=0; i<SIZE; i++) { // every word is different, so that its place is known
			text.append(word(i)).append(' ');
		}
		for (Storage storage : TestHelper.getDefaultTestStorages()) {
			Corpus corpus = CorpusManager.getCorpus(storage, new FlexibleParameters(new String[] {"string="+text, "accessPassword=access", "adminPassword=admin"}));

			for (String password : new String[] {"access", "admin", ""}) {
				boolean isLimited = password.isEmpty();

				// all of the words at once, by asking for how they start
				DocumentTerms documentTerms = getDocumentTerms(storage, corpus, password, "query=^w*", "withPositions=true");
				assertEquals(SIZE, documentTerms.getTotal());
				for (DocumentTerm term : documentTerms) {
					int position = position(term.getTerm());
					assertArrayEquals(new int[] {isLimited ? position/100*100 : position}, term.getPositions());
				}

				// as many bins as there are words, for a single word and for all of them
				int[] bins = getDocumentTerms(storage, corpus, password, "query="+word(357), "withDistributions=raw").iterator().next().getRawDistributions(SIZE);
				assertEquals(1, bins[isLimited ? 300 : 357]);
				for (DocumentTerm term : getDocumentTerms(storage, corpus, password, "withDistributions=raw")) {
					int position = position(term.getTerm());
					assertEquals(1, term.getRawDistributions(SIZE)[isLimited ? position/100*100 : position]);
				}

				// ordinary bins are the same with and without the password
				assertEquals(1, getDocumentTerms(storage, corpus, password, "query="+word(357), "withDistributions=raw").iterator().next().getRawDistributions(10)[3]);

				CorpusSegmentTerms segmentTerms = new CorpusSegmentTerms(storage, getParameters(corpus, password, "segments="+SIZE));
				segmentTerms.run();
				assertEquals(isLimited ? SIZE/100 : SIZE/2, segmentTerms.segmentMarkers.size());

				try {
					getDocumentTerms(storage, corpus, password, "withPositions=true");
					assertFalse(isLimited);
				} catch (CorpusAccessException e) {
					assertTrue(isLimited);
				}
			}
		}
	}

	private String word(int i) {
		return "w"+(char) ('a'+i/100)+(char) ('a'+i/10%10)+(char) ('a'+i%10);
	}

	private int position(String word) {
		return (word.charAt(1)-'a')*100+(word.charAt(2)-'a')*10+word.charAt(3)-'a';
	}

	private FlexibleParameters getParameters(Corpus corpus, String password, String... params) {
		FlexibleParameters parameters = new FlexibleParameters(params);
		parameters.setParameter("corpus", corpus.getId());
		parameters.setParameter("password", password);
		return parameters;
	}

	private DocumentTerms getDocumentTerms(Storage storage, Corpus corpus, String password, String... params) throws IOException {
		DocumentTerms documentTerms = new DocumentTerms(storage, getParameters(corpus, password, params));
		documentTerms.run();
		return documentTerms;
	}

}
