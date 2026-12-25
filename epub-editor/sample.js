/* A small book to try things on, built here so the editor never opens empty. */
async function makeSample() {
  const wrap = (title, body) => `<?xml version="1.0" encoding="utf-8"?>
<!DOCTYPE html>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" xml:lang="en" lang="en">
<head><title>${title}</title><link rel="stylesheet" type="text/css" href="../style.css"/></head>
<body>
${body}
</body>
</html>
`;
  const art = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 600 800" width="600" height="800"><defs><linearGradient id="s" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#17486b"/><stop offset="1" stop-color="#f3a26d"/></linearGradient></defs>
<path fill="url(#s)" d="M0 0h600v560H0z"/><circle cx="430" cy="470" r="62" fill="#ffe2b0"/><path fill="#ffe9bd" opacity=".45" d="M262 236 0 120v170z"/>
<path fill="#1d6374" d="M0 540h600v260H0z"/><path fill="#ffe2b0" opacity=".5" d="M372 556h116v5H372zm14 20h88v5h-88zm18 20h52v5h-52z"/>
<path fill="#123c49" d="M0 690c90-70 170-104 270-96 90 8 130 70 330 96v110H0z"/><path fill="#fff" d="m232 600 16-330h56l16 330z"/><path fill="#d5452b" d="m238 480 5-90h66l5 90zM246 320l2-50h56l2 50z"/>
<path fill="#c9d4d6" d="m284 270 20 0 16 330h-24z" opacity=".55"/><path fill="#ffe9a8" d="M254 218h44v44h-44z"/><path fill="#1c2f36" d="M244 260h64v12h-64zM248 218l28-34 28 34z"/>
<text x="300" y="86" text-anchor="middle" font-family="Georgia,serif" font-size="50" fill="#fff">The Tide Keeper</text><text x="300" y="126" text-anchor="middle" font-family="Georgia,serif" font-size="24" fill="#ffe2b0">A sample book</text></svg>`;
  const one = ['The light had been out for eleven days when Mara came back to the island, and nobody on the quay would say why. They told her about the ferry, which was late, and the bread, which was worse than last year, and they looked over her shoulder at the rock while they said it.',
    'She carried one bag. In it were two jumpers, a tin of grease, and the brass key her aunt had posted without a letter. The key was wrapped in a page torn from a tide table, with one line underlined twice: <em>low water, 04:12</em>.',
    '“You’ll want the causeway,” said the boatman. “It’s only there an hour.”', '“I know how long it’s there.”', '“Your aunt knew too,” he said, and went back to his rope.',
    'The path out to the lighthouse was a line of flat stones, green on their edges, that rose from the sea twice a day like the back of something sleeping. As a child she had counted them aloud. There were two hundred and six. She counted again now, under her breath, and at the far end she made it two hundred and seven.',
    'The door was not locked. Inside, the stairs went up in their slow white curl, and the air smelled of paraffin and cold tea. A cup stood on the third step. It was half full, and when she touched it, it was warm.',
    'Mara set down her bag. She thought about calling out, and decided against it. Whoever was upstairs had heard the door. Let them speak first.',
    'Nobody did. After a while there was a sound from the lamp room, a small patient ticking, as of a clock being wound by someone with all the time in the world.'];
  const two = ['Her aunt’s logbooks filled a whole wall. Each had a year on the spine and a pencil tied to it with string. They recorded wind, cloud and passing ships, and for forty years they recorded nothing else.',
    'The last one was different. From March the entries grew longer. The ships had no names in them. The wind was described as if it had opinions.',
    'On the final page there was a drawing of the causeway from above, every stone numbered, and beside the last stone a small neat cross.', 'Mara turned the page over. On the back, in the same hand, it said: <strong>Don’t step on the new one.</strong>',
    'She sat for a long time with the book open on her knees. Outside, the sea came up over the stones one by one, and she listened to it count.'];
  const files = {
    'META-INF/container.xml': `<?xml version="1.0"?>\n<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>`,
    'OEBPS/book.opf': `<?xml version="1.0" encoding="utf-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid" xml:lang="en">
<metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
<dc:identifier id="uid">urn:uuid:6f0c1f1e-3a52-4c7e-9a43-7d1b7c2e5a10</dc:identifier>
<dc:title>The Tide Keeper (sample)</dc:title>
<dc:language>en</dc:language>
<dc:creator>Sample author</dc:creator>
<meta property="dcterms:modified">2025-01-01T00:00:00Z</meta>
<meta name="cover" content="cover-img"/>
</metadata>
<manifest>
<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
<item id="css" href="style.css" media-type="text/css"/>
<item id="cover-img" href="images/cover.svg" media-type="image/svg+xml" properties="cover-image"/>
<item id="cover" href="text/cover.xhtml" media-type="application/xhtml+xml"/>
<item id="ad" href="text/advert.xhtml" media-type="application/xhtml+xml"/>
<item id="c1" href="text/chapter-1.xhtml" media-type="application/xhtml+xml"/>
<item id="blank" href="text/blank.xhtml" media-type="application/xhtml+xml"/>
<item id="c2" href="text/chapter-2.xhtml" media-type="application/xhtml+xml"/>
<item id="promo" href="text/newsletter.xhtml" media-type="application/xhtml+xml"/>
</manifest>
<spine><itemref idref="cover"/><itemref idref="ad"/><itemref idref="c1"/><itemref idref="blank"/><itemref idref="c2"/><itemref idref="promo"/></spine>
</package>
`,
    'OEBPS/nav.xhtml': `<?xml version="1.0" encoding="utf-8"?>\n<!DOCTYPE html>\n<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>Contents</title></head><body><nav epub:type="toc"><h1>Contents</h1><ol><li><a href="text/cover.xhtml">Cover</a></li><li><a href="text/advert.xhtml">Also from this publisher</a></li><li><a href="text/chapter-1.xhtml">1. Low water</a></li><li><a href="text/chapter-2.xhtml">2. The logbooks</a></li><li><a href="text/newsletter.xhtml">Join our newsletter</a></li></ol></nav></body></html>`,
    'OEBPS/style.css': 'body{font-family:Georgia,serif;line-height:1.55;margin:0 4%}\nh1,h2{font-weight:normal;text-align:center;margin:2em 0 1.4em}\np{margin:0;text-indent:1.4em}\nh2+p{text-indent:0}\n.center{text-align:center;text-indent:0;margin:1em 0}\nimg{max-width:100%}\n',
    'OEBPS/images/cover.svg': art,
    'OEBPS/text/cover.xhtml': wrap('Cover', '<p class="center"><img src="../images/cover.svg" alt="A red and white lighthouse at sunset"/></p>'),
    'OEBPS/text/advert.xhtml': wrap('Also from this publisher', '<h2>Also from this publisher</h2>\n<p class="center">Three more sea stories, out this spring.</p>\n<p class="center">Ask for them at your bookshop.</p>'),
    'OEBPS/text/chapter-1.xhtml': wrap('Low water', '<h2>1. Low water</h2>\n' + one.map(p => `<p>${p}</p>`).join('\n')),
    'OEBPS/text/blank.xhtml': wrap('Blank', '<p>\u00a0</p>'),
    'OEBPS/text/chapter-2.xhtml': wrap('The logbooks', '<h2>2. The logbooks</h2>\n' + two.map(p => `<p>${p}</p>`).join('\n')),
    'OEBPS/text/newsletter.xhtml': wrap('Join our newsletter', '<h2>Join our newsletter</h2>\n<p class="center">Get a free story every month.</p>')
  };
  return new Book(new Map(Object.entries(files)), 'OEBPS/book.opf');
}
