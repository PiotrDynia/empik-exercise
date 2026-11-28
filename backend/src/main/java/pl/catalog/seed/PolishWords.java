package pl.catalog.seed;

import java.util.List;

/** Word pools for generated data. Values need no business sense, only a believable look. */
final class PolishWords {

	private PolishWords() {
	}

	static final List<String> ROOT_CATEGORIES = List.of(
			"Książki", "Elektronika", "Dom i ogród", "Moda", "Zabawki", "Sport", "Muzyka", "Filmy",
			"Zdrowie i uroda", "Motoryzacja", "Biuro", "Gry");

	static final List<String> CATEGORY_WORDS = List.of(
			"Literatura", "Kryminał", "Fantastyka", "Reportaż", "Poezja", "Biografie", "Poradniki", "Historia",
			"Nauka", "Komiksy", "Podręczniki", "Słowniki", "Albumy", "Przewodniki", "Kuchnia", "Dla dzieci",
			"Młodzieżowe", "Romans", "Thriller", "Horror", "Klasyka", "Filozofia", "Psychologia", "Ekonomia",
			"Laptopy", "Smartfony", "Tablety", "Telewizory", "Słuchawki", "Głośniki", "Aparaty", "Monitory",
			"Drukarki", "Akcesoria", "Kable", "Ładowarki", "Konsole", "Podzespoły", "Sieć", "Nawigacja",
			"Meble", "Oświetlenie", "Dekoracje", "Tekstylia", "Narzędzia", "Ogród", "Grill", "Łazienka",
			"Sypialnia", "Przechowywanie", "Sprzątanie", "Garnki", "Noże", "Porcelana", "Szkło", "Rośliny",
			"Sukienki", "Koszule", "Spodnie", "Kurtki", "Swetry", "Obuwie", "Torebki", "Biżuteria",
			"Zegarki", "Bielizna", "Czapki", "Szaliki", "Okulary", "Paski", "Plecaki", "Walizki",
			"Klocki", "Lalki", "Puzzle", "Pluszaki", "Gry planszowe", "Modele", "Pojazdy", "Edukacyjne",
			"Rowery", "Fitness", "Bieganie", "Turystyka", "Pływanie", "Narty", "Tenis", "Piłka nożna",
			"Wędkarstwo", "Kemping", "Siłownia", "Joga", "Rolki", "Wspinaczka", "Jazda konna", "Golf",
			"Rock", "Pop", "Jazz", "Klasyczna", "Hip-hop", "Elektroniczna", "Winyle", "Ścieżki dźwiękowe",
			"Dramat", "Komedia", "Animacja", "Dokument", "Seriale", "Sensacja", "Familijne", "Kino polskie",
			"Pielęgnacja", "Perfumy", "Makijaż", "Suplementy", "Higiena", "Golenie", "Włosy", "Paznokcie",
			"Opony", "Oleje", "Car audio", "Części", "Chemia", "Fotelik", "Dywaniki", "Bagażniki",
			"Papier", "Długopisy", "Segregatory", "Kalendarze", "Zeszyty", "Plany", "Etui", "Organizery",
			"Nowości", "Bestsellery", "Promocje", "Premium", "Eko", "Vintage", "Mini", "Profesjonalne");

	static final List<String> FIRST_NAMES = List.of(
			"Anna", "Maria", "Katarzyna", "Małgorzata", "Agnieszka", "Barbara", "Ewa", "Krystyna", "Elżbieta",
			"Zofia", "Joanna", "Magdalena", "Monika", "Olga", "Wisława", "Jan", "Piotr", "Andrzej", "Krzysztof",
			"Stanisław", "Tomasz", "Paweł", "Józef", "Marcin", "Marek", "Michał", "Grzegorz", "Jerzy",
			"Tadeusz", "Adam", "Łukasz", "Zbigniew", "Ryszard", "Dariusz", "Henryk", "Mariusz", "Kazimierz",
			"Wojciech", "Robert", "Jacek", "Bolesław", "Czesław", "Szczepan", "Jakub", "Mateusz");

	static final List<String> SURNAMES = List.of(
			"Nowak", "Kowalski", "Wiśniewski", "Wójcik", "Kowalczyk", "Kamiński", "Lewandowski", "Zieliński",
			"Szymański", "Woźniak", "Dąbrowski", "Kozłowski", "Jankowski", "Mazur", "Kwiatkowski", "Krawczyk",
			"Piotrowski", "Grabowski", "Nowakowski", "Pawłowski", "Michalski", "Nowicki", "Adamczyk", "Dudek",
			"Zając", "Wieczorek", "Jabłoński", "Król", "Majewski", "Olszewski", "Jaworski", "Wróbel",
			"Malinowski", "Pawlak", "Witkowski", "Walczak", "Stępień", "Górski", "Rutkowski", "Michalak",
			"Sikora", "Ostrowski", "Baran", "Duda", "Szewczyk", "Tomaszewski", "Pietrzak", "Marciniak",
			"Wróblewski", "Zalewski", "Jakubowski", "Jasiński", "Zawadzki", "Sadowski", "Bąk", "Chmielewski",
			"Włodarczyk", "Borkowski", "Czarnecki", "Sawicki", "Sokołowski", "Urbański", "Kubiak", "Maciejewski",
			"Szczepański", "Kucharski", "Wilk", "Kalinowski", "Lis", "Mazurek", "Wysocki", "Adamski",
			"Kaźmierczak", "Wasilewski", "Sobczak", "Czerwiński", "Andrzejewski", "Cieślak", "Głowacki",
			"Zakrzewski", "Kołodziej", "Sikorski", "Krajewski", "Gajewski", "Szymczak", "Szulc", "Baranowski",
			"Laskowski", "Brzeziński", "Makowski", "Ziółkowski", "Przybylski", "Domański", "Nowacki", "Borowski",
			"Błaszczyk", "Chojnacki", "Ciesielski", "Mróz", "Szczepaniak", "Wesołowski", "Górecki", "Krupa");

	/** Nouns/adjectives for publisher names, product titles and generic dictionary values. */
	static final List<String> WORDS = List.of(
			"Aurora", "Bałtyk", "Cień", "Dąb", "Echo", "Feniks", "Galaktyka", "Horyzont", "Iskra", "Jantar",
			"Kompas", "Latarnia", "Meridian", "Nurt", "Orzeł", "Pióro", "Kwadrat", "Rubin", "Sokół", "Tęcza",
			"Ul", "Wiatr", "Zenit", "Źródło", "Żagiel", "Atlas", "Brzask", "Cyrkiel", "Delta", "Elipsa",
			"Fala", "Gwiazda", "Harfa", "Impuls", "Jaskółka", "Klucz", "Lira", "Mozaika", "Nova", "Orbita",
			"Pegaz", "Kwiat", "Rytm", "Słońce", "Tarcza", "Uroczysko", "Wektor", "Zamek", "Arkada", "Bursztyn",
			"Cytadela", "Dolina", "Ekliptyka", "Forteca", "Granit", "Hejnał", "Ikar", "Jutrzenka", "Kaskada",
			"Lazur", "Magnolia", "Nefryt", "Oaza", "Perła", "Ruta", "Szafir", "Topaz", "Wisła", "Zorza",
			"Akord", "Babilon", "Cezura", "Dynamo", "Eden", "Figa", "Gaj", "Hel", "Indygo", "Kobalt",
			"Lotos", "Malachit", "Neon", "Onyks", "Pryzmat", "Kwarc", "Rezonans", "Sfera", "Tygiel", "Wir");

	static final List<String> ADJECTIVES = List.of(
			"Nowy", "Wielki", "Mały", "Złoty", "Srebrny", "Cichy", "Dziki", "Stary", "Jasny", "Ciemny",
			"Szybki", "Lekki", "Mocny", "Wierny", "Ostatni", "Pierwszy", "Tajemniczy", "Zielony", "Czerwony",
			"Błękitny", "Północny", "Południowy", "Ukryty", "Daleki", "Bliski", "Wesoły", "Smutny", "Królewski",
			"Klasyczny", "Nowoczesny", "Kompaktowy", "Profesjonalny", "Domowy", "Miejski", "Leśny", "Górski");

	static final List<String> PRODUCT_NOUNS = List.of(
			"zestaw", "komplet", "model", "pakiet", "edycja", "wydanie", "seria", "kolekcja", "album", "opowieść",
			"kronika", "przewodnik", "poradnik", "lampa", "stolik", "fotel", "kubek", "plecak", "zegarek",
			"głośnik", "słuchawki", "kurtka", "bluza", "buty", "rower", "namiot", "piłka", "klocki", "gra",
			"płyta", "film", "krem", "szampon", "perfumy", "organizer", "notes", "kalendarz", "ładowarka");

	static final List<String> COLOURS = List.of(
			"biały", "czarny", "szary", "grafitowy", "srebrny", "złoty", "beżowy", "brązowy", "czerwony",
			"bordowy", "różowy", "fioletowy", "granatowy", "niebieski", "błękitny", "turkusowy", "zielony",
			"oliwkowy", "miętowy", "żółty", "musztardowy", "pomarańczowy", "koralowy", "kremowy", "ecru",
			"khaki", "miedziany", "wielokolorowy");

	static final List<String> SIZES = List.of(
			"XXS", "XS", "S", "M", "L", "XL", "XXL", "3XL", "4XL", "34", "36", "38", "40", "42", "44", "46",
			"48", "50", "uniwersalny", "dziecięcy");

	static final List<String> LANGUAGES = List.of(
			"polski", "angielski", "niemiecki", "francuski", "hiszpański", "włoski", "rosyjski", "ukraiński",
			"czeski", "słowacki", "litewski", "szwedzki", "norweski", "duński", "fiński", "niderlandzki",
			"portugalski", "węgierski", "rumuński", "grecki", "turecki", "japoński", "chiński", "koreański",
			"arabski", "hebrajski", "łaciński", "esperanto");

	static final List<String> BINDINGS = List.of("miękka", "twarda", "spiralna", "zintegrowana", "kieszonkowa");

	static final List<String> MATERIALS = List.of(
			"bawełna", "len", "wełna", "jedwab", "poliester", "wiskoza", "skóra naturalna", "ekoskóra",
			"drewno", "bambus", "stal nierdzewna", "aluminium", "szkło", "ceramika", "porcelana", "tworzywo",
			"silikon", "guma", "papier", "karton", "kamień", "marmur", "mosiądz", "miedź");

	static final List<String> BRAND_SYLLABLES = List.of(
			"ko", "ra", "vi", "tex", "lu", "mo", "zen", "ta", "pol", "ex", "ar", "no", "vel", "si", "do",
			"max", "ny", "tri", "gal", "fi", "ro", "lin", "ka", "per", "on", "sa", "bel", "tor", "mi", "dex");

	/** Generic attribute names for the long tail of attributes. */
	static final List<String> FEATURE_NOUNS = List.of(
			"Parametr", "Cecha", "Właściwość", "Wariant", "Klasa", "Seria", "Typ", "Standard", "Wykończenie",
			"Zastosowanie", "Certyfikat", "Wymiar", "Profil", "Funkcja", "Tryb", "Złącze", "Moduł", "Norma");
}
