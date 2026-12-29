package org.voyanttools.trombone.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;

import org.junit.Test;
import org.voyanttools.trombone.storage.Storage;
import org.voyanttools.trombone.storage.file.FileStorage;
import org.voyanttools.trombone.tool.corpus.CorpusManager;
import org.voyanttools.trombone.tool.corpus.CorpusTerms;
import org.voyanttools.trombone.util.FlexibleParameters;
import org.voyanttools.trombone.util.TestHelper;

public class CategoriesTest {

	@Test
	public void test() throws IOException {
		for (Storage storage : TestHelper.getDefaultTestStorages()) {
			System.out.println("Testing with "+storage.getClass().getSimpleName()+": "+storage.getLuceneManager().getClass().getSimpleName());
			testCategories(storage);
		}
	}
	
	private void testCategories(Storage storage) throws IOException {
		FlexibleParameters parameters;
		if (storage instanceof FileStorage) {
			File file = TestHelper.copyFileToTemporaryTestStorageDirectory((FileStorage)storage, TestHelper.getResource("udhr/udhr-en.txt").getAbsolutePath());
			parameters = new FlexibleParameters(new String[]{"file="+file});
		} else {
			parameters = new FlexibleParameters(new String[]{"file="+TestHelper.getResource("udhr/udhr-en.txt")});
		}
		Corpus corpus = CorpusManager.getCorpus(storage, parameters);
	
		Categories categories;
		
		CorpusTerms corpusTerms;

		categories = Categories.getCategories(storage, corpus, "");
		assertTrue(categories.isEmpty());

		categories = Categories.getCategories(storage, corpus, "auto");
		assertTrue(categories.hasCategory("positive"));
		
		categories = Categories.getCategories(storage, corpus, "en");
		assertTrue(categories.hasCategory("positive"));
		
		categories = Categories.getCategories(storage, corpus, "categories.h_posneg");
		assertTrue(categories.hasCategory("Positiv"));
		
		categories = Categories.getCategories(storage, corpus, "categories.en");
		assertTrue(categories.hasCategory("positive"));
		
		parameters.setParameter("categories", "auto");
		parameters.setParameter("query", "@positive");
		corpusTerms = new CorpusTerms(storage, parameters);
		corpusTerms.run();
		assertEquals(1, corpusTerms.getTotal());
		for (CorpusTerm term : corpusTerms) {
			assertEquals("@positive", term.getTerm());
			assertEquals(62, term.getRawFrequency());
		}
		
		parameters.setParameter("categories", "auto");
		parameters.setParameter("query", "^@positive");
		corpusTerms = new CorpusTerms(storage, parameters);
		corpusTerms.run();
		assertEquals(18, corpusTerms.getTotal());
		for (CorpusTerm term : corpusTerms) {
			assertEquals("right", term.getTerm());
			assertEquals(27, term.getRawFrequency());
			break;
		}
		
		String id = storage.storeString("{\"categories\":{\"human\":[\".*man\"]}}", Storage.Location.object);
		categories = Categories.getCategories(storage, corpus, id);
		assertTrue(categories.hasCategory("human"));
		
		parameters.setParameter("categories", id);
		parameters.setParameter("query", "@human");
		corpusTerms = new CorpusTerms(storage, parameters);
		corpusTerms.run();
		assertEquals(1, corpusTerms.getTotal());
		for (CorpusTerm term : corpusTerms) {
			assertEquals(5, term.getRawFrequency());
		}
		
	}

	/**
	 * British spellings should count in the English lists as their American equivalents do.
	 */
	@Test
	public void testBritishSpellings() throws IOException {
		String american = "honor honor favorite favorable honorable rumor dishonor skepticism";
		String british = "honour honour favourite favourable honourable rumour dishonour scepticism";
		for (Storage storage : TestHelper.getDefaultTestStorages()) {
			for (String text : new String[] {american, british}) {
				assertEquals(text, 5, getCategoryFrequency(storage, text, "@positive"));
				assertEquals(text, 3, getCategoryFrequency(storage, text, "@negative"));
			}
		}
	}

	private int getCategoryFrequency(Storage storage, String text, String category) throws IOException {
		FlexibleParameters parameters = new FlexibleParameters(new String[]{"string="+text, "categories=en", "query="+category});
		Corpus corpus = CorpusManager.getCorpus(storage, parameters);
		parameters.setParameter("corpus", corpus.getId());
		CorpusTerms corpusTerms = new CorpusTerms(storage, parameters);
		corpusTerms.run();
		int frequency = 0;
		for (CorpusTerm term : corpusTerms) {
			frequency += term.getRawFrequency();
		}
		return frequency;
	}

}
