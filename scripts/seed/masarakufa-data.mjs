// Demo data for "Masarakufa High School": ZIMSEC & Cambridge subjects, 40 instructors, learners.
// Names are invented for demo purposes. Cambridge syllabus codes are the published ones.

export const SCHOOL = {
  name: 'Masarakufa High School',
  domain: 'masarakufa.ac.zw',
  head: { name: 'Grace Chiweshe', email: 'head@masarakufa.ac.zw' },
  deputy: { name: 'Admire Mutizwa', email: 'deputy@masarakufa.ac.zw' },
};

export const CATEGORIES = [
  { key: 'ZO', name: 'ZIMSEC O Level', description: 'Zimbabwe School Examinations Council Ordinary Level (Forms 1–4).', level: 'INTERMEDIATE' },
  { key: 'ZA', name: 'ZIMSEC A Level', description: 'ZIMSEC Advanced Level (Forms 5–6).', level: 'ADVANCED' },
  { key: 'CI', name: 'Cambridge IGCSE', description: 'Cambridge International General Certificate of Secondary Education.', level: 'INTERMEDIATE' },
  { key: 'CA', name: 'Cambridge AS & A Level', description: 'Cambridge International AS & A Level.', level: 'ADVANCED' },
];

/** q(text, [options], correctIndex, explanation) */
const q = (text, options, correct, explanation = null) => ({ text, options, correct, explanation });

export const SUBJECTS = {
  maths: {
    name: 'Mathematics',
    sections: [
      ['Number & algebra', ['Indices, surds and standard form', 'Solving linear and quadratic equations']],
      ['Geometry & mensuration', ['Angles, polygons and circle theorems', 'Area, volume and similar shapes']],
      ['Trigonometry & statistics', ['Sine, cosine and tangent rules', 'Averages, probability and data handling']],
    ],
    questions: [
      q('Solve 2x + 5 = 17.', ['x = 4', 'x = 6', 'x = 11', 'x = 8.5'], 1, 'Subtract 5 then divide by 2: 12 ÷ 2 = 6.'),
      q('Area of a circle of radius 7 cm (use π = 22/7)?', ['44 cm²', '154 cm²', '49 cm²', '308 cm²'], 1, 'πr² = 22/7 × 49 = 154.'),
      q('sin 30° equals', ['0.5', '0.866', '1', '0.707'], 0),
      q('The mean of 2, 4, 6 and 8 is', ['4', '5', '6', '20'], 1, 'Sum 20 ÷ 4 = 5.'),
      q('Factorise x² − 9.', ['(x − 3)²', '(x − 3)(x + 3)', '(x − 9)(x + 1)', 'x(x − 9)'], 1, 'Difference of two squares.'),
    ],
  },
  pure: {
    name: 'Pure Mathematics',
    sections: [
      ['Calculus', ['Differentiation and its applications', 'Integration techniques and areas']],
      ['Algebra & functions', ['Logarithms and exponentials', 'Sequences, series and the binomial theorem']],
      ['Trigonometry & vectors', ['Trigonometric identities and equations', 'Vectors in two and three dimensions']],
    ],
    questions: [
      q('d/dx (x³) =', ['3x²', 'x²', '3x', 'x⁴/4'], 0),
      q('∫ 2x dx =', ['2', 'x² + C', '2x² + C', 'x + C'], 1),
      q('log₁₀ 1000 =', ['2', '3', '10', '100'], 1),
      q('The derivative of sin x is', ['−cos x', 'cos x', 'tan x', '−sin x'], 1),
      q('Sum of the interior angles of a hexagon?', ['540°', '720°', '900°', '360°'], 1, '(n − 2) × 180° = 4 × 180°.'),
    ],
  },
  english: {
    name: 'English Language',
    sections: [
      ['Reading', ['Comprehension: finding and inferring meaning', 'Summary writing in your own words']],
      ['Writing', ['Narrative and descriptive compositions', 'Letters, reports and speeches']],
      ['Language use', ['Grammar, punctuation and spelling', 'Figures of speech and vocabulary']],
    ],
    questions: [
      q('A synonym of "benevolent" is', ['kind', 'angry', 'lazy', 'clever'], 0),
      q('Which sentence is correct?', ['Neither of the boys have finished.', 'Neither of the boys has finished.', 'Neither of the boy has finish.', 'Neither boys has finished.'], 1, '"Neither" takes a singular verb.'),
      q('"The wind whispered through the trees" is an example of', ['simile', 'personification', 'hyperbole', 'alliteration'], 1),
      q('The plural of "criterion" is', ['criterions', 'criteria', 'criterias', 'criterium'], 1),
      q('A summary should be written', ['by copying key sentences', 'in your own words', 'with new examples added', 'only as a list of words'], 1),
    ],
  },
  esl: {
    name: 'English as a Second Language',
    sections: [
      ['Reading & listening', ['Skimming and scanning for detail', 'Listening for gist and specific information']],
      ['Writing', ['Informal and formal emails', 'Articles and reviews']],
      ['Speaking', ['Fluency and pronunciation', 'Discussion and opinion language']],
    ],
    questions: [
      q('A synonym of "rapid" is', ['slow', 'quick', 'calm', 'late'], 1),
      q('Choose the correct form: "She ___ to school every day."', ['go', 'goes', 'going', 'gone'], 1),
      q('Which is a formal email greeting?', ['Hey!', 'Dear Sir or Madam,', 'Yo,', 'Hi there!!'], 1),
      q('"Skimming" a text means reading it', ['word by word', 'quickly for the general idea', 'aloud', 'backwards'], 1),
      q('The opposite of "ancient" is', ['old', 'modern', 'historic', 'antique'], 1),
    ],
  },
  literature: {
    name: 'Literature in English',
    sections: [
      ['Prose', ['Plot, setting and narrative voice', 'Characterisation and themes']],
      ['Poetry', ['Form, structure and rhyme', 'Imagery and poetic devices']],
      ['Drama & essay skills', ['Reading a play for performance', 'Writing a critical literature essay']],
    ],
    questions: [
      q('A sonnet has how many lines?', ['12', '14', '16', '10'], 1),
      q('The protagonist of a story is', ['the narrator only', 'the main character', 'the villain', 'the author'], 1),
      q('"Things Fall Apart" was written by', ['Ngũgĩ wa Thiong\'o', 'Chinua Achebe', 'Wole Soyinka', 'Chimamanda Adichie'], 1),
      q('"Nervous Conditions" was written by Zimbabwean author', ['Tsitsi Dangarembga', 'Dambudzo Marechera', 'NoViolet Bulawayo', 'Charles Mungoshi'], 0),
      q('A simile makes a comparison using', ['"is" or "was"', '"like" or "as"', 'only colours', 'sounds'], 1),
    ],
  },
  shona: {
    name: 'ChiShona',
    sections: [
      ['Mutauro (language)', ['Girama: noun classes and verbs', 'Tsumo nemadimikira: proverbs and idioms']],
      ['Kunyora (writing)', ['Rondedzero: writing compositions', 'Tsamba: letter writing']],
      ['Uvaranomwe (literature)', ['Ngano nenhetembo: folktales and poetry', 'Kuongorora bhuku: studying a set book']],
    ],
    questions: [
      q('In ChiShona, a "tsumo" is', ['a song', 'a proverb', 'a riddle', 'a news report'], 1),
      q('"Madimikira" are', ['idioms', 'poems', 'songs', 'letters'], 0),
      q('"Rondedzero" refers to', ['a composition', 'a dance', 'a recipe', 'a sport'], 0),
      q('"Ngano" are', ['folktales', 'prayers', 'laws', 'maps'], 0),
      q('"Nhetembo" means', ['a novel', 'a poem', 'a play', 'a speech'], 1),
    ],
  },
  combined: {
    name: 'Combined Science',
    sections: [
      ['Biology', ['Cells, nutrition and health', 'Ecology and the environment']],
      ['Chemistry', ['Matter, elements and compounds', 'Acids, bases and salts']],
      ['Physics', ['Forces, energy and motion', 'Electricity in the home']],
    ],
    questions: [
      q('The chemical symbol for sodium is', ['S', 'So', 'Na', 'Sd'], 2),
      q('The SI unit of force is the', ['joule', 'newton', 'watt', 'pascal'], 1),
      q('Photosynthesis uses carbon dioxide and', ['oxygen', 'water', 'nitrogen', 'glucose'], 1),
      q('A solution with pH 7 is', ['acidic', 'alkaline', 'neutral', 'corrosive'], 2),
      q('Pure water boils at sea level at', ['90 °C', '100 °C', '110 °C', '0 °C'], 1),
    ],
  },
  biology: {
    name: 'Biology',
    sections: [
      ['Cells & organisms', ['Cell structure and organelles', 'Movement in and out of cells']],
      ['Human physiology', ['Nutrition and digestive enzymes', 'Transport, respiration and the heart']],
      ['Plants & ecology', ['Photosynthesis and transport in plants', 'Ecosystems and human impact']],
    ],
    questions: [
      q('Aerobic respiration takes place mainly in the', ['nucleus', 'mitochondrion', 'ribosome', 'vacuole'], 1),
      q('Which blood vessel carries blood away from the heart?', ['vein', 'artery', 'capillary', 'lymph vessel'], 1),
      q('The enzyme in saliva that digests starch is', ['lipase', 'pepsin', 'amylase', 'trypsin'], 2),
      q('Water is transported up a plant in the', ['phloem', 'xylem', 'cambium', 'epidermis'], 1),
      q('Which gas is released during photosynthesis?', ['carbon dioxide', 'oxygen', 'nitrogen', 'methane'], 1),
    ],
  },
  chemistry: {
    name: 'Chemistry',
    sections: [
      ['Atomic structure', ['Atoms, isotopes and the periodic table', 'Ionic and covalent bonding']],
      ['Reactions', ['Moles and chemical equations', 'Rates of reaction and equilibrium']],
      ['Applied chemistry', ['Acids, bases and titration', 'Organic chemistry: alkanes and alkenes']],
    ],
    questions: [
      q('The atomic number of carbon is', ['12', '6', '14', '8'], 1),
      q('The chemical formula of water is', ['HO₂', 'H₂O', 'H₂O₂', 'OH'], 1),
      q('Which of these is a noble gas?', ['nitrogen', 'argon', 'chlorine', 'oxygen'], 1),
      q('The bonding in sodium chloride is', ['covalent', 'ionic', 'metallic', 'hydrogen'], 1),
      q('The pH of a neutral solution at 25 °C is', ['0', '7', '10', '14'], 1),
    ],
  },
  physics: {
    name: 'Physics',
    sections: [
      ['Mechanics', ['Speed, velocity and acceleration', 'Forces, work, energy and power']],
      ['Waves', ['Properties of waves and sound', 'Light: reflection and refraction']],
      ['Electricity', ['Current, voltage and resistance', 'Magnetism and electromagnetic induction']],
    ],
    questions: [
      q('Speed is calculated as', ['distance × time', 'distance ÷ time', 'time ÷ distance', 'mass × velocity'], 1),
      q('The SI unit of power is the', ['joule', 'newton', 'watt', 'volt'], 2),
      q('Ohm\'s law states that', ['V = IR', 'P = IV²', 'F = ma', 'E = mc²'], 0),
      q('Light bends when it enters glass because', ['its colour changes', 'its speed changes', 'it gains energy', 'glass is opaque'], 1),
      q('The SI unit of force is the', ['newton', 'pascal', 'kilogram', 'joule'], 0),
    ],
  },
  history: {
    name: 'History',
    sections: [
      ['Pre-colonial Zimbabwe', ['Great Zimbabwe and the Mutapa state', 'The Rozvi and Ndebele states']],
      ['Colonial period', ['The First Chimurenga / Umvukela (1896–97)', 'Nationalism and the liberation struggle']],
      ['World history', ['Causes and results of the First World War', 'Africa after independence: the OAU and AU']],
    ],
    questions: [
      q('Zimbabwe became independent on', ['11 November 1965', '18 April 1980', '1 January 1980', '12 September 1890'], 1),
      q('The First Chimurenga took place in', ['1896–1897', '1914–1918', '1966–1979', '1890–1891'], 0),
      q('The walls of Great Zimbabwe are built of', ['bricks and cement', 'granite blocks without mortar', 'wood and mud', 'iron sheets'], 1),
      q('The First World War began in', ['1905', '1914', '1939', '1918'], 1),
      q('The Organisation of African Unity was founded in', ['1945', '1963', '1980', '2002'], 1),
    ],
  },
  geography: {
    name: 'Geography',
    sections: [
      ['Physical geography', ['Weather, climate and rainfall in Zimbabwe', 'Rivers, landforms and the Zambezi']],
      ['Human geography', ['Population and settlement', 'Agriculture, mining and industry']],
      ['Skills', ['Map reading and grid references', 'Fieldwork and data presentation']],
    ],
    questions: [
      q('Victoria Falls is on the', ['Limpopo River', 'Zambezi River', 'Save River', 'Nile River'], 1),
      q('The highest mountain in Zimbabwe is', ['Mount Nyangani', 'Mount Kilimanjaro', 'Chimanimani Peak', 'Mount Darwin'], 0),
      q('Lake Kariba was formed by', ['a volcano', 'a dam on the Zambezi', 'glaciers', 'a meteor'], 1),
      q('The Equator is latitude', ['0°', '23.5° N', '90° N', '45° S'], 0),
      q('The capital city of Zimbabwe is', ['Bulawayo', 'Harare', 'Gweru', 'Mutare'], 1),
    ],
  },
  accounts: {
    name: 'Principles of Accounts',
    sections: [
      ['Foundations', ['The accounting equation and double entry', 'Books of original entry']],
      ['Ledgers & checks', ['The trial balance and errors', 'Bank reconciliation statements']],
      ['Final accounts', ['Income statement and statement of financial position', 'Depreciation and adjustments']],
    ],
    questions: [
      q('The accounting equation is', ['Assets = Capital + Liabilities', 'Assets = Capital − Liabilities', 'Capital = Assets + Liabilities', 'Liabilities = Assets + Capital'], 0),
      q('An increase in an asset is recorded on the', ['debit side', 'credit side', 'balance sheet only', 'trial balance only'], 0),
      q('The main purpose of a trial balance is to', ['calculate profit', 'check the arithmetical accuracy of the ledger', 'pay suppliers', 'record cash sales'], 1),
      q('Depreciation means', ['an increase in asset value', 'spreading the cost of a non-current asset over its useful life', 'selling an asset', 'paying tax'], 1),
      q('A credit note is sent by', ['the buyer to the seller', 'the seller to the buyer', 'the bank to the customer', 'an employee to the employer'], 1),
    ],
  },
  commerce: {
    name: 'Commerce',
    sections: [
      ['Trade', ['Production and the chain of distribution', 'Retail and wholesale trade']],
      ['Aids to trade', ['Banking and methods of payment', 'Insurance and transport']],
      ['Business units', ['Sole traders, partnerships and companies', 'Advertising and consumer protection']],
    ],
    questions: [
      q('Barter is', ['buying on credit', 'exchanging goods for goods without money', 'selling online', 'paying by cheque'], 1),
      q('A wholesaler', ['buys in bulk from producers and sells to retailers', 'only sells to consumers', 'manufactures goods', 'is a bank'], 0),
      q('The insurance principle of "utmost good faith" is called', ['indemnity', 'uberrimae fidei', 'subrogation', 'contribution'], 1),
      q('A cheque is a written order to', ['a bank to pay money', 'a shop to deliver goods', 'a school to admit a pupil', 'a court'], 0),
      q('The shortest channel of distribution is', ['producer → wholesaler → retailer → consumer', 'producer → consumer', 'producer → agent → consumer', 'producer → retailer → consumer'], 1),
    ],
  },
  business: {
    name: 'Business Studies',
    sections: [
      ['Business activity', ['Economic sectors and business objectives', 'Types of business organisation']],
      ['Marketing & operations', ['Market research and the marketing mix', 'Production, costs and break-even']],
      ['People & finance', ['Motivation and leadership', 'Sources of finance and cash flow']],
    ],
    questions: [
      q('A sole trader has', ['limited liability', 'unlimited liability', 'shareholders', 'a board of directors'], 1),
      q('SWOT stands for', ['Sales, Wages, Output, Tax', 'Strengths, Weaknesses, Opportunities, Threats', 'Supply, Wants, Orders, Trade', 'Staff, Work, Office, Time'], 1),
      q('The primary sector is about', ['providing services', 'extracting raw materials', 'manufacturing goods', 'retailing'], 1),
      q('At the break-even point', ['profit is maximised', 'total revenue equals total cost', 'costs are zero', 'sales are zero'], 1),
      q('Primary market research data is', ['collected first-hand', 'taken from government reports', 'old sales records', 'from the internet only'], 0),
    ],
  },
  economics: {
    name: 'Economics',
    sections: [
      ['The basic problem', ['Scarcity, choice and opportunity cost', 'Economic systems']],
      ['Markets', ['Demand, supply and price determination', 'Elasticity and market failure']],
      ['Macroeconomics', ['Inflation, unemployment and GDP', 'Government policy and international trade']],
    ],
    questions: [
      q('Opportunity cost is', ['the price of a good', 'the next best alternative forgone', 'the total cost of production', 'a tax'], 1),
      q('As price rises, quantity demanded usually', ['rises', 'falls', 'stays the same', 'doubles'], 1),
      q('Inflation is', ['a fall in prices', 'a sustained rise in the general price level', 'a rise in unemployment', 'more exports'], 1),
      q('GDP stands for', ['Gross Domestic Product', 'General Development Plan', 'Government Debt Payment', 'Gross Daily Price'], 0),
      q('Scarcity exists because', ['resources are limited and wants are unlimited', 'prices are high', 'money is printed', 'trade is free'], 0),
    ],
  },
  cs: {
    name: 'Computer Science',
    sections: [
      ['Data representation', ['Binary, denary and hexadecimal', 'Text, images and sound as data']],
      ['Hardware & software', ['The CPU and the fetch-execute cycle', 'Memory, storage and operating systems']],
      ['Programming', ['Algorithms, flowcharts and pseudocode', 'Programming with variables, loops and arrays']],
    ],
    questions: [
      q('The number 5 in binary is', ['110', '101', '111', '100'], 1),
      q('CPU stands for', ['Central Processing Unit', 'Computer Power Unit', 'Control Program Utility', 'Central Print Unit'], 0),
      q('Which memory loses its contents when power is off?', ['ROM', 'RAM', 'SSD', 'Flash drive'], 1),
      q('An algorithm is', ['a computer brand', 'a step-by-step set of instructions to solve a problem', 'a type of virus', 'a spreadsheet'], 1),
      q('One byte is', ['4 bits', '8 bits', '16 bits', '1024 bits'], 1),
    ],
  },
  agriculture: {
    name: 'Agriculture',
    sections: [
      ['Soils', ['Soil formation, types and pH', 'Soil fertility and fertilisers']],
      ['Crop production', ['Maize and small grains production', 'Crop rotation, pests and diseases']],
      ['Animal production', ['Poultry and broiler management', 'Cattle and small livestock']],
    ],
    questions: [
      q('Yellowing of older leaves on maize often shows a lack of', ['nitrogen', 'iron', 'oxygen', 'calcium'], 0),
      q('A main benefit of crop rotation is that it', ['uses more fertiliser', 'reduces pests and diseases and maintains fertility', 'needs no labour', 'increases soil erosion'], 1),
      q('The main staple crop in Zimbabwe is', ['wheat', 'maize', 'rice', 'cassava'], 1),
      q('Most crops grow best in soil with a pH of about', ['3–4', '6–7', '9–10', '12–13'], 1),
      q('Which crop is a legume that fixes nitrogen?', ['maize', 'groundnuts', 'sorghum', 'tobacco'], 1),
    ],
  },
  heritage: {
    name: 'Heritage Studies',
    sections: [
      ['Identity', ['Unhu / Ubuntu and national values', 'National symbols and the flag']],
      ['Our heritage', ['Heritage sites: Great Zimbabwe, Khami and the Matobo Hills', 'Liberation heritage and national days']],
      ['Citizenship', ['The Constitution, rights and responsibilities', 'Zimbabwe and regional cooperation (SADC)']],
    ],
    questions: [
      q('"Unhu / Ubuntu" is best described as', ['a sport', 'humanness: respect and care for others', 'a type of food', 'a political party'], 1),
      q('Which emblem on the national flag comes from Great Zimbabwe?', ['the Zimbabwe Bird', 'a lion', 'an eagle', 'a tree'], 0),
      q('Heroes\' Day is commemorated in', ['April', 'August', 'December', 'May'], 1),
      q('The supreme law of Zimbabwe is the', ['Bible', 'Constitution', 'Police Act', 'Education Act'], 1),
      q('SADC stands for', ['Southern African Development Community', 'South Africa Defence Council', 'Social Aid Development Committee', 'Sub-Saharan Agricultural Development Corp'], 0),
    ],
  },
  frs: {
    name: 'Family & Religious Studies',
    sections: [
      ['Religions', ['African Traditional Religion', 'Christianity, Islam and other faiths']],
      ['Family', ['Family roles and relationships', 'Marriage, rites of passage and customs']],
      ['Morality', ['Moral values and decision making', 'Religion, health and the environment']],
    ],
    questions: [
      q('Who received the Ten Commandments?', ['Abraham', 'Moses', 'David', 'Paul'], 1),
      q('The holy book of Islam is the', ['Bible', 'Qur\'an', 'Torah', 'Vedas'], 1),
      q('The "Golden Rule" teaches us to', ['treat others as we would like to be treated', 'always win', 'save money', 'obey only adults'], 0),
      q('In African Traditional Religion, ancestors (vadzimu / amadlozi) are seen as', ['enemies', 'intermediaries between people and God', 'only historical figures', 'gods of war'], 1),
      q('According to the Gospels, Jesus was born in', ['Nazareth', 'Bethlehem', 'Jerusalem', 'Egypt'], 1),
    ],
  },
};

/** [name, subject key, [[category key, title, price, syllabus code?]]] */
export const INSTRUCTORS = [
  ['Tendai Moyo', 'maths', [['ZO', 'Mathematics: Complete Revision', 10], ['CI', 'Mathematics', 18, '0580']]],
  ['Rutendo Mapfumo', 'maths', [['ZO', 'Mathematics: Problem Solving for Paper 2', 8]]],
  ['Farai Dube', 'pure', [['ZA', 'Pure Mathematics', 18]]],
  ['Kudakwashe Gumbo', 'pure', [['CA', 'Mathematics', 30, '9709']]],
  ['Perseverance Gondo', 'maths', [['CI', 'Mathematics (Extended) Exam Prep', 20, '0580']]],
  ['Rumbidzai Chikwanha', 'english', [['ZO', 'English Language', 10]]],
  ['Chiedza Mhlanga', 'esl', [['CI', 'English as a Second Language', 18, '0510']]],
  ['Vimbai Zhou', 'literature', [['ZO', 'Literature in English', 9]]],
  ['Memory Ndlovu', 'literature', [['ZA', 'Literature in English', 16]]],
  ['Nyasha Mutasa', 'shona', [['ZO', 'ChiShona', 8]]],
  ['Ropafadzo Kamba', 'shona', [['ZA', 'ChiShona', 15]]],
  ['Takudzwa Marufu', 'combined', [['ZO', 'Combined Science', 10]]],
  ['Ruvimbo Chirwa', 'combined', [['ZO', 'Combined Science: Practical Skills', 0]]],
  ['Simbarashe Nyathi', 'biology', [['ZO', 'Biology', 10], ['CI', 'Biology', 18, '0610']]],
  ['Tatenda Sibanda', 'biology', [['ZA', 'Biology', 18]]],
  ['Tsitsi Machingura', 'biology', [['CA', 'Biology', 30, '9700']]],
  ['Blessing Mpofu', 'chemistry', [['ZO', 'Chemistry', 10], ['CI', 'Chemistry', 18, '0620']]],
  ['Tinashe Chari', 'chemistry', [['ZA', 'Chemistry', 18]]],
  ['Patience Mudzingwa', 'physics', [['CI', 'Physics', 18, '0625']]],
  ['Kelvin Munemo', 'physics', [['ZO', 'Physics', 10]]],
  ['Godfrey Mukwena', 'physics', [['ZA', 'Physics', 18], ['CA', 'Physics', 30, '9702']]],
  ['Precious Mavhunga', 'history', [['ZO', 'History', 9]]],
  ['Edmore Shumba', 'history', [['CI', 'History', 16, '0470']]],
  ['Munyaradzi Gwatidzo', 'geography', [['ZO', 'Geography', 9]]],
  ['Shingai Matonga', 'geography', [['ZA', 'Geography', 16], ['CI', 'Geography', 16, '0460']]],
  ['Lovemore Chidziva', 'accounts', [['ZO', 'Principles of Accounts', 10]]],
  ['Fadzai Mushonga', 'accounts', [['CI', 'Accounting', 18, '0452'], ['CA', 'Accounting', 28, '9706']]],
  ['Panashe Mlambo', 'commerce', [['ZO', 'Commerce', 9]]],
  ['Anesu Chigumba', 'business', [['CI', 'Business Studies', 18, '0450']]],
  ['Nokuthula Khumalo', 'business', [['ZA', 'Business Studies', 16]]],
  ['Thandiwe Ngwenya', 'economics', [['ZA', 'Economics', 16]]],
  ['Gift Chakanetsa', 'economics', [['CI', 'Economics', 18, '0455'], ['CA', 'Economics', 28, '9708']]],
  ['Wellington Hove', 'cs', [['ZO', 'Computer Science', 10]]],
  ['Sekai Mandaza', 'cs', [['CI', 'Computer Science', 18, '0478']]],
  ['Kundai Rusere', 'cs', [['CA', 'Computer Science', 30, '9618']]],
  ['Sipho Moyo', 'cs', [['ZA', 'Computer Science', 18]]],
  ['Chipo Nyamande', 'agriculture', [['ZO', 'Agriculture', 9]]],
  ['Mufaro Chivandire', 'agriculture', [['ZO', 'Agriculture: Practical Farming Projects', 0]]],
  ['Brian Mangwende', 'heritage', [['ZO', 'Heritage Studies', 0]]],
  ['Ashley Madzima', 'frs', [['ZO', 'Family & Religious Studies', 8], ['ZA', 'Family & Religious Studies', 14]]],
];

export const FIRST_NAMES = ['Tanaka', 'Tinotenda', 'Ruvarashe', 'Nyasha', 'Kudzai', 'Tafara', 'Anotida', 'Munashe', 'Ropafadzo', 'Tadiwa',
  'Rufaro', 'Tawananyasha', 'Chenai', 'Kupakwashe', 'Mitchell', 'Natasha', 'Panashe', 'Tatenda', 'Vongai', 'Wadzanai',
  'Ngonidzashe', 'Shamiso', 'Tapiwa', 'Nokuthula', 'Sibusiso', 'Thando', 'Lindiwe', 'Bongani', 'Rudo', 'Ayanda'];
export const SURNAMES = ['Mutasa', 'Chikore', 'Gumbo', 'Ncube', 'Dube', 'Mhlanga', 'Mapfumo', 'Sithole', 'Nyoni', 'Mukanya',
  'Chirwa', 'Marufu', 'Banda', 'Phiri', 'Mazarura', 'Tshuma', 'Zvavamwe', 'Mujuru', 'Chingwaru', 'Matambanadzo'];

export const REVIEW_TEXTS = {
  5: ['Excellent course — the worked examples made everything click before my exams.', 'Clear notes and very good past-paper style questions.',
    'Best teacher! I finally understand this topic.', 'The quizzes helped me find my weak areas quickly.'],
  4: ['Very helpful, I would like more practice questions per topic.', 'Good explanations, easy to follow on my phone.',
    'Well organised and close to the syllabus.'],
  3: ['Useful, but some lessons are short.', 'Good overview — I needed extra reading for the harder topics.'],
};
