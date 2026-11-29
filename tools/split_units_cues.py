"""按语义线索把词归到单元（推断）；每条标 unit_inferred=true。"""
import json, pathlib

TITLES = {
 "BJ-3A": ["Unit One Hello, New Friends!", "Unit Two Numbers Around Us", "Unit Three Lovely Animals",
           "Unit Five I Can Do Many Things", "Unit Six Colours, Colours", "Unit Seven Meet My Family"],
 "BJ-3B": ["Unit One Keep Things in Order", "Unit Two Get to Know the Weather", "Unit Three Seasons in My Eyes",
           "Unit Five This Is My Day", "Unit Six Get to Know My Week", "Unit Seven My Favourite Food"],
 "BJ-4A": ["Unit One Share and Care", "Unit Two Be Good Friends", "Unit Three Be a Nice Person",
           "Unit Five Enjoy Eating", "Unit Six Get Close to Nature", "Unit Seven Be Together"],
 "BJ-5A": ["Unit One My Favourite Things", "Unit Two Traditional Festivals and Culture", "Unit Three Grow up in Labour",
           "Unit Five Travel Around China", "Unit Six Our World", "Unit Seven Sports Around the World"],
 "BJ-6A": ["Unit One A Wonderful Summer Holiday", "Unit Two Stay Safe and Healthy", "Unit Three Technology and Our Lives",
           "Unit Five Famous People", "Unit Six Our Clothes", "Unit Seven The Chinese Zodiac"],
}
CUES = {
 "BJ-3A": [
   "good|morning|afternoon|evening|night|hello|nice|meet|name|miss|mr|friend|this|your|you|he|how|fine|class|help|what",
   "one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|many|new|old|pencil|star|sit|yes|basketball|there",
   "panda|duck|hen|cow|horse|sheep|cute|elephant|ear|nose|lion|tiger|cat|bird|pet|tail|beautiful|neck|arm|wing|take care of|that|big|long",
   "can|do|dance|play|piano|sing|we|ping-pong|let|jump|rope|easy|child|clean|put|sweep|floor|blackboard|book|girl|room|wash|dish|read|school|show",
   "black|yellow|blue|green|red|look|colour|mix|orange|purple|magic|like|brown|bear|grape|red scarf|pink|flower|rainbow|indigo|make|butterfly|everywhere|bee",
   "who|boy|brother|sister|too|mum|dad|photo|eye|man|strong|uncle|aunt|hair|cousin|super|cook|she|driver|nurse|singer|bed|parent|doctor|teacher|kind|student|love",
 ],
 "BJ-3B": [
   "where|in|box|cap|on|next to|schoolbag|ruler|my|under|english|desk|the|in order|clothes|these|trousers|behind|sock|shorts|pen|doll|chinese|tidy",
   "weather|rainy|snowy|windy|cold|snow|sunny|hot|rain|kite|umbrella|wear|coat|cloudy|raincoat|ok",
   "spring|summer|autumn|winter|season|year|warm|cool|mountain|sweater|skirt|shirt|golden|leaf|row|boat|walk|ice|ice-skating|climb|tree|river|fish|sleep|lot|for",
   "get up|time|up|hurry|half|past|go|birthday|party|happy|hand|short|wake|lunch|home|forty-five|twenty|thirty|forty|at|art|draw|kid|classroom",
   "monday|tuesday|wednesday|thursday|friday|saturday|sunday|week|spacewoman|day|library|space|sport|when|film|museum|about|to|often|always|football|opera|beijing opera|study|also|not|pool",
   "breakfast|bread|milk|egg|fruit|very|hungry|thirsty|juice|dinner|piece|picnic|food|drink|favourite|hot dog|chicken|lovely|rice|noodles|water|meat|healthy|candy",
 ],
 "BJ-4A": [
   "worried|late|worry|just in time|welcome|feel|today|so|excited|matter|sad|find|dog|cry|together|with",
   "model plane|angry|better|calm down|fix|his|mouse|come|have|idea|stop|but|animal|different|interesting|story|brush|remember|poem|hard|may|try",
   "ill|call|her|tomorrow|should|rest|wait|mouth|best|share|little|small|excuse me|please|bat|use|sorry|would|open|door|problem|must|stand|polite|could",
   "sandwich|tomato|potato|meatball|eat|steak|soup|dessert|ice cream|chopsticks|them|cut|knife|fork|right|left|apple|salad|first|next|then|plate|last|get|monkey|banana|garden|want",
   "nature|internet|everything|air|around|live|without|farm|feed|pig|smell|listen|hear|glass|turn|after|sun|bad|start|forest|cross|gift",
   "firework|january|goal|fifty|sixty|spring festival|mrs|lucky money|wish|mean|lantern festival|february|riddle|guess|of|loud|sound|run",
 ],
 "BJ-5A": [
   "which|journey|difficult|ancient|india|pigsy|subject|maths|music|calligraphy|pe|important|over|quiet|place|hill|take|some|delicious|us",
   "practice|every|write|character|mid-autumn festival|fifteenth|eighth|month|calendar|usually|middle|moon|cake|any|double ninth festival|ninth|elder|here|life|something|care|tomb-sweeping day|traditional|mostly|tomb|their|national|public",
   "solar term|crop|north|grow|harvest|keep|store up|camp|trip|pick|vegetable|set|ourselves|myself|never|before|take out|rubbish|all|helper|poster|ask|service|sort|wall|helpful|recyclable|harmful|waste|bag|bin|south|ball",
   "will|amazing|famous|hometown|stay|a few|by|choice|train|car|sure|only|hour|high-speed train|convenient|more than|plan|p.m.|history|busy|leave|a.m.|say|ride|bike|east|west|view|clear|slow|map",
   "china|asia|rooster|north america|uk|europe|capital|city|france|paris|speak|french|canadian|london|river thames|other|big ben|clock|heavy|tower|wheel|sky wheel|bank|top|report|new delhi|taj mahal|wonder|italy|rome|venice|taxi|un|new york|work|popular",
   "badminton|hit|miss|another|british|much|tennis|rugby|lesson|team|really|news|skiing|ice hockey|age|medal|olympics|exciting|single|double",
 ],
 "BJ-6A": [
   "northeast|beach|wonderful|meaningful|national library of china|on foot|china science and technology museum|far from|baby|chick|sometimes|go fishing|daytime|university|toronto|ottawa|hospital|move",
   "head|helmet|follow|safety|rule|stomachache|touch|bowl|advice|too much|right after|those|fire|turn into|candle|danger|talk|exit|right away|cover|lift|firefighter|put out|blow|or|cup|stranger|body|someone|reason|uncomfortable|secret",
   "technology|tradition|collect|in the past|keep in touch|change|communication|anytime|anywhere|reach|smart education of china|platform|vr|for example|finland|railway|connect|go into service|think|build|beidou navigation satellite system|earth|satellite|machine|as before",
   "role model|musician|march of the volunteers|national anthem|person|educator|education|collection|reader|denmark|friendly|sugar pill|develop|polio|spread|vaccine|even|december|million|save ... from|who|up to|worth|inventor|movable-type printing|invention|knowledge|light bulb|experiment|poet|friendship|recite",
   "germany|lose|speech|dress|a pair of|reuse|cut down on|in need|useless|make use of|health|wrong|environment|police|outdoors|keep ... away|heat|glow|spacesuit|uniform|mask|mean",
   "zodiac|be named after|rat|ox|dragon|snake|goat|paper-cutting|during|find out|stamp|set|meaning|race|finish|winner|stone|finally|fall back",
 ],
}

for code, titles in TITLES.items():
    p = pathlib.Path(f"wordbank/{code}.json"); d = json.loads(p.read_text(encoding="utf-8"))
    ws = [w for u in d["units"] for w in u["words"]]
    assign, hits, amb = [], 0, 0
    for w in ws:
        low = w["word"].lower()
        idxs = [i for i, cue in enumerate(CUES[code]) if any(k in low for k in cue.split("|"))]
        if len(idxs) == 1:
            assign.append(idxs[0]); hits += 1
        elif idxs:
            assign.append(idxs[0]); amb += 1
        else:
            assign.append(None)
    # 未命中的词跟随前一个已定单元
    last = 0
    for i, a in enumerate(assign):
        if a is None: assign[i] = last
        else: last = a
    units = []
    for i, title in enumerate(titles):
        seq = [w for w, a in zip(ws, assign) if a == i]
        for k, w in enumerate(seq):
            w["unit"] = i + 1
            w["id"] = f"{code}-u{i+1}-{w['word'].lower()}"
            w["unit_inferred"] = True
        units.append({"unit": i + 1, "title": title, "words": seq})
        print(code, i + 1, title, len(seq))
    d["units"] = units
    d["_note"] = d["_note"] + " 单元按语义线索推断归位（unit_inferred=true），非教材原标注。"
    p.write_text(json.dumps(d, ensure_ascii=False, indent=1), encoding="utf-8")
    print(code, "unique", hits, "ambiguous", amb, "total", len(ws))
