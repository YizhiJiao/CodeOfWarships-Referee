// Original fleet emblems. All coordinates are local, bow to the right.
// The silhouettes are deliberately exaggerated to read at replay thumbnail size.
function fleetBrush (ctx) {
  function path (pts) {
    ctx.beginPath()
    ctx.moveTo(pts[0], pts[1])
    for (let i = 2; i < pts.length; i += 2) ctx.lineTo(pts[i], pts[i + 1])
  }
  function face (fill, ...pts) {
    path(pts)
    ctx.fillStyle = fill
    ctx.fill()
  }
  function edge (color, width, ...pts) {
    path(pts)
    ctx.lineWidth = width
    ctx.strokeStyle = color
    ctx.stroke()
  }
  function band (color, x, y, w, h) {
    ctx.fillStyle = color
    ctx.fillRect(x, y, w, h)
  }
  return { face, edge, band }
}

/** Small map symbol, 100 × 22, centered at the origin, 0 degrees points right. */
export function drawHull (ctx, type, color) {
  ctx.save()
  const { face, edge, band } = fleetBrush(ctx)
  const dark = '#081e30', pale = '#e9faff'
  ctx.lineJoin = 'round'
  ctx.scale(1, [1, .92, .79][type])
  const shoulder = [24, 17, 7][type], stern = [-34, -28, -20][type]
  const outline = [-48, -7, stern, -9, shoulder, -9, 37, -5, 48, 0, 37, 5,
    shoulder, 9, stern, 9, -48, 7, -48, -7]
  edge(dark, 4, ...outline)
  face(color, ...outline)
  face('#071e3647', -47, 0, 46, 0, 34, 5, shoulder, 9, stern, 9, -47, 7)
  edge(pale, 1.8, -47, -6.5, stern, -9, shoulder, -9, 37, -5, 46, 0)
  face(pale, 25, -4, 36, 0, 25, 4, 28, 0)
  const w = [30, 23, 16][type]
  face(dark, -w / 2, -5, w / 2, -5, w / 2 + 4, 0, w / 2, 5, -w / 2, 5)
  band(pale, w / 2 - 6, -3, 5, 6)
  band(color, -w / 2 + 3, -2, 5, 4)
  band(dark, -38, -6.5, 4, 13)
  if (type !== 2) band(dark, -31, -7, 3.5, 14)
  ctx.restore()
}

// Original drawings for the roster. The three silhouettes share a baseline,
// but have independent contours. All dimensions here are drawing coordinates.
export function drawProfile (c, type) {
  c.save()
  c.scale(.5,.5)
  const light='#ddecf4', steel='#aec8d8', shade='#84a4b7', dark='#465f70'
  const fill=(d,ink=light)=>{c.fillStyle=ink;c.fill(new Path2D(d))}
  function line(d,w=3,ink=light){
    c.lineWidth=w;c.strokeStyle=ink;c.stroke(new Path2D(d))
  }
  function block(x,y,w,h,ink=light){ c.fillStyle=ink;c.fillRect(x,y,w,h) }
  function row(x,y,n,dx=9,w=5,h=4,ink=dark){
    for(let i=0;i<n;i++)block(x+i*dx,y,w,h,ink)
  }
  function hull(d,sheer,lower,edge){
    c.save()
    c.clip(new Path2D(d))
    const paint=c.createLinearGradient(0,251,0,316)
    paint.addColorStop(0,light)
    paint.addColorStop(.68,'#b4cedd')
    paint.addColorStop(1,'#95b4c7')
    block(0,210,1200,110,paint)
    fill(lower,'#7c9eb4')
    line(sheer,5,'#f0fbff')
    line(edge,2.2,'#8cabbc')
    block(0,312,1200,4,'#68899f')
    c.restore()
  }
  // Deliberately broken horizontal bands keep the structure legible after reduction.
  function deckEdge(x,y,w){
    block(x,y,w,5,light);block(x+4,y+5,w-8,3,shade)
  }
  function rails(x,y,n,dx=10) {
    row(x,y,n,dx,2,9,steel)
    block(x,y,(n-1)*dx,1.65,light)
  }
  function gallery(x,y,n) {
    for(let i=0;i<n;i++){
      const u=x+i*18
      fill('M'+u+' '+y+'h12v6l-4 4h-6Z',steel)
      block(u+4,y+2,5,3,shade)
    }
    line('M'+(x-3)+' '+y+'h'+n*18,2.5)
  }
  function local(x,y,s,draw) {
    c.save();c.translate(x,y);c.scale(s,Math.abs(s));draw();c.restore()
  }
  function raised(x,y,s) {
    local(x,y,s,()=>{
      fill('M-31 1V-7H-38V-26L-28-30H14L29-23L38-12V-7H29V1Z')
      fill('M-38-26L-26-28V-8H-38Z M16-27L29-23L38-12H29Z',steel)
      block(-23,-25,23,2,steel)
      line('M-37-25L-25-28H16',2.4,'#fff')
      fill('M-31-7H29V-3H-31Z',shade)
      fill('M24-20L113-28V-23L27-13Z')
      line('M43-15L111-21',2.2,steel)
    })
  }
  function cabin(x,y,s) {
    local(x,y,s,()=>{
      fill('M-20 1V-7H-23L-21-19L-10-24H10L17-17L20-5H15V1Z')
      fill('M-21-18L-11-21V-6H-22Z',steel)
      line('M12-15L46-21',4)
      block(-15,-7,31,3,shade)
    })
  }
  function vents(x,y,n,dx=24) {
    for(let i=0;i<n;i++)local(x+dx*i,y,1,()=>{
      fill('M-8 1V-6H-10V-11H8V-5H6V1Z',steel)
      block(-6,-15,6,6);line('M3-10l7-7',2)
    })
  }
  function lattice(x,y,s) {
    local(x,y,s,()=>{
      line('M-15 0L-2-97H3L15 0M-11-22L8-47L-6-69L4-87M11-22L-8-47L6-69L-4-87',3.5)
      line('M-19-92H17M-30-80H27M-29-81L0-66L26-81M0-90V-117',3)
      block(-9,-101,18,8); block(-4,-109,9,9)
    })
  }
  function flag(x,y) {
    line('M'+x+' '+(y-7)+'v31',2.4)
    local(x,y,1,()=>fill('M0 0C-11-4-17 3-30-1L-29 9Q-18 13-13 9Q-6 6 0 10Z',steel))
  }
  function crane(x,y,s) {
    local(x,y,s,()=>{
      fill('M-8 0L-7-10H-3L9-42L17-39L3-10H6L8 0Z')
      line('M-4-9L12-43L65-51L65-47L13-37M-6-8L-12-17L12-43M19-38L30-45L35-41L46-48L52-44L63-50',2.4)
      line('M63-47V-33',1.5,steel)
    })
  }
  c.lineJoin='round'
  c.lineCap='round'
  if(type===0){
    // Iowa — very long foredeck, rising sheer, close-set forward tower and stack.
    line('M249 261L435 147L611 108L749 221 M435 147L615 148 M395 229L435 159L510 237 M610 114L539 208',1.65,shade)
    line('M433 242L433 125M429 219L431 147M421 162H444M415 177H455M424 151H441',3.2)
    fill('M426 147V131H440V147Z M416 185L434 207L453 185Z',steel)
    flag(429,154)
    fill('M447 232V179L487 176L491 228Z M555 214V169L597 164L599 215Z')
    fill('M445 179L446 171L477 159L485 174L489 177Z M552 168L553 159L586 148L595 159L599 166Z',steel)
    line('M445 179L489 177 M553 168L598 166',4)
    fill('M449 185H461V225H449Z M556 174H569V212H556Z',shade)
    line('M444 183V221M493 181V226M551 174V209',2.6,steel)
    // A continuous, asymmetric skyline instead of repeating one mast shape.
    fill('M564 240V207H585V191H599V137H614V133H628V147H642V164H648V195H659V219H682V240Z')
    fill('M589 210H607V148H616V208H626V221H588Z',steel)
    line('M607 142V85M615 146V106M588 119H629M581 135H649M588 136L604 150M638 137L626 151',3.6)
    fill('M590 93L620 89L622 114L593 117Z')
    line('M597 96L599 114 M605 94L607 113 M614 94L615 111 M594 104L620 101',1.7,shade)
    fill('M618 142V129H623V120H637V125H645V140Z M642 178V161H649V151H659V161H664V180Z')
    line('M629 124V107M617 115L643 110M620 109L641 105M653 158V140M643 147H662',3.4)
    deckEdge(604,139,48);deckEdge(586,167,73)
    row(617,151,4,7,4,6)
    line('M592 171L604 184L617 171L632 184L645 171',3,steel)
    block(591,172,7,26); block(611,182,31,9)
    row(613,184,4,8,5,5)
    line('M482 173L484 153M610 113L605 78M401 229L398 159M670 205L673 169',2.1)
    fill('M323 264V238H350V221H366V187H381V217H407V230H435V216H485V201H517V210H551V199H610V210H650V201H682V213H705V233H739V260Z')
    fill('M354 224H385V239H363V250H337V239H354Z M487 204H507V231H487Z M586 188H623V200H586Z M654 202H671V220H654Z',steel)
    block(362,178,26,12);block(354,185,42,4)
    line('M376 181V165 M364 173L387 170M363 170L368 166M388 170L385 164',3)
    cabin(338,242,-.75); cabin(704,235,.85)
    cabin(408,239,-.79); cabin(511,222,-.76);cabin(545,223,.8);cabin(674,221,.76)
    deckEdge(349,221,49);deckEdge(591,195,91)
    row(604,204,8,9,6,5)
    fill('M272 281V261H313V253H363V239H391V228H470V234H557V224H647V231H701V245H768V267H829V280Z')
    fill('M313 260H358V249H418V275H313Z M452 233H555V250H452Z M588 229H625V265H588Z M705 248H742V272H705Z',steel)
    deckEdge(344,242,100);deckEdge(480,228,78);deckEdge(602,230,87)
    row(359,253,6);row(618,240,7)
    line('M429 215v-13h10v13M478 210v-18h-9M533 209v-19M528 199h12M686 212v-20',3,steel)
    rails(496,193,6,10);rails(606,188,6,10)
    gallery(475,249,5);gallery(610,255,5)
    raised(287,278,-1.05);raised(779,254,1.07);raised(876,274,1.07)
    fill('M740 276V253H812V276Z M841 275V270H911V275Z',steel)
    cabin(397,273,-.89);cabin(469,260,-.9);cabin(526,271,1);cabin(589,257,.89);cabin(659,269,.91)
    vents(191,276,3,17);vents(324,259,2);vents(431,271,1);vents(697,263,2,19);vents(958,271,2,21)
    crane(21,279,.88)
    line('M54 270H160M60 275H156M62 270L86 279M101 270L132 279',3.4)
    fill('M65 264L83 260L102 260L116 252L123 252L119 261L153 258L147 264L96 267Z')
    rails(85,271,10);rails(999,260,9)
    rails(755,262,10);rails(908,263,6);rails(57,272,5)
    fill('M1005 269v-8h21v-8h15l4 7h12v8Z M1070 266v-7h8v-10h8v9h7v8Z')
    line('M1029 257l-3-14M1072 254h17M247 265v-20M265 255v-13M802 234v-12M863 249v-9',2)
    line('M13 281L8 252M1176 257L1174 228M1100 266V255H1121V263',2.8)
    hull('M8 279L230 277L550 274L919 272Q1087 269 1194 250Q1190 270 1178 281Q1166 292 1160 316H77Q22 314 10 303Z',
         'M10 280L434 275L919 272Q1087 269 1194 250',
         'M7 284Q37 303 179 305H949Q1129 304 1191 265L1170 320H0Z',
         'M78 291L897 285Q1044 282 1124 274')
    row(122,287,15,8,3,3);row(726,281,8,8,3,3)
    fill('M1157 266h13l-8 7Z',dark)
  } else if(type===1){
    // Des Moines — squared aft deck, single broad funnel, bridge with long wings.
    line('M278 267L482 142L598 125L830 246 M478 143L538 214L594 137 M488 144L612 161',1.8,shade)
    line('M484 219L480 123M463 148H495M474 156H489M453 175H498M459 174L484 190L495 175M481 129L467 113V132H487',3.4)
    block(472,132,16,9)
    flag(477,149)
    fill('M527 245L526 183L568 179L569 244Z M524 183V175L562 166L567 177L571 182Z')
    fill('M526 189H538V231H526Z M560 187H568V226H560Z',steel)
    line('M523 184L572 181',4)
    line('M583 227L597 152L611 206 M597 205V96 M586 164L578 141M566 140H618 M578 143L596 161L616 141 M604 139L617 113V139',3.6)
    line('M589 189L606 177M593 176L607 192M476 136L478 106M461 128L461 105L478 116L461 128',2.5)
    block(592,112,10,9);block(582,135,14,6)
    fill('M327 270V244H361V234H393V219H420V195H436V220H471V211H491V233H525V222H589V202H608V188H617V208H630V170H646V205H660V181H676V193H708V211H730V237H757V254H808V274Z')
    {
      block(418,190,21,8); block(628,165,20,7)
      line('M427 192V177M418 183H435M639 168V149M628 155L650 157M669 187V161M661 168L680 160',3.6)
      fill('M595 210V198H724V213H714V239H586V213Z')
      fill('M599 215H666V221H607V241H596Z M400 222H436V244H400Z M630 171H637V198H630Z',steel)
      deckEdge(595,197,132);deckEdge(581,219,154); deckEdge(392,218,82)
      row(613,206,12,9,6,6);row(419,228,6,9,5,5)
      rails(694,188,4);rails(397,210,4)
      line('M704 196v-25M710 202v-12M398 215v-18M587 204h-11v-14',2.5)
    }
    fill('M282 280V258H323V247H379V237H468V231H493V235H640V234H707V249H817V278Z')
    fill('M322 251H417V268H322Z M461 238H684V267H461Z M761 240H830V271H761Z',steel)
    cabin(348,248,-.97);cabin(735,243,1);cabin(399,263,-.73);cabin(697,265,.72)
    deckEdge(379,241,75);deckEdge(485,237,141);deckEdge(642,235,64)
    gallery(532,258,7);gallery(392,259,5)
    rails(327,241,5);rails(437,230,5);rails(730,242,5)
    for(const x of [488,537,603,657]){
      fill('M'+(x-14)+' 269v-19l-6-6v-6h40v6l-6 6v19Z')
      block(x-12,250,7,19,shade)
      block(x-5,228,10,12)
      line('M'+x+' 231l8 -11',3)
    }
    fill('M765 267V241H834V275H765Z M854 275V270H917V275Z',steel)
    raised(275,274,-.94);raised(804,242,.95);raised(884,272,.95)
    deckEdge(255,271,53)
    vents(222,274,2,18);vents(307,260,1);vents(975,268,2);vents(1073,262,2,18)
    crane(27,276,1.25)
    fill('M81 275V267H202L187 274Z',steel)
    line('M12 279L7 242M1177 254L1174 225M1040 267L1038 238M1028 246H1048',3)
    rails(103,263,12);rails(926,261,5);rails(792,263,6);rails(1010,257,6)
    line('M41 273v-14M631 173v-26M420 218v-18M1056 264v-12h13v8M1110 259v-12h21v7',3)
    fill('M229 274v-6h18v6Z M367 243v-17h11v13Z M752 244v-13h8v13Z M994 268v-7h13v7Z')
    hull('M7 274H858Q1060 270 1194 249C1182 271 1180 290 1178 316H26L9 288Z',
         'M7 275H858Q1060 270 1194 249',
         'M3 281L32 301H1043Q1148 296 1191 267V319H9Z',
         'M35 287H846Q1090 282 1142 273')
    row(114,283,13,8,3,3);row(910,280,13,9,3,3)
    fill('M1162 265h12l-9 9Z',dark)
  } else {
    // Gearing — slender hull with a strong sweep toward the bow. Keep the
    // open space between stacks and the rake of the single tall mast clear.
    line('M128 276L450 157L745 91L937 240 M454 152L731 129 M749 119L797 188 M675 208L746 98L776 209',1.9,shade)
    line('M734 225L749 71M743 112L713 97M743 139L776 136 M752 112L784 101 M741 161L716 157 M736 174L768 168',4)
    line('M744 128L776 110M754 100L748 73L743 94L756 94 M728 118L768 118',3)
    block(742,72,14,7);block(759,109,7,11);block(763,91,5,12)
    flag(742,142)
    lattice(449,267,.95)
    fill('M320 254L309 180L343 174L359 255Z M589 252L576 174L614 167L628 250Z')
    fill('M309 187L304 175L337 163L344 177Z M577 180L570 167L608 154L615 170Z')
    line('M306 176L338 164 M571 168L608 155',3.5,steel)
    fill('M313 192L323 190L336 248H322Z M580 188L593 185L603 244H590Z',steel)
    line('M308 185L347 178M575 178L617 171',5)
    line('M302 168L314 240M344 199L369 194M572 198L580 248H610',3.2)
    fill('M175 281V250H219V236H241V244H269V220H342V243H377V257H447V262H550V248H599V232H649V208H683V222H715V186H794V203H845V237H887V270Z')
    fill('M240 249H275V270H236Z M303 228H327V255H303Z M654 215H681V255H654Z M717 196H745V234H717Z',steel)
    fill('M696 209V195H714V188H763V174H792V181H814V195H835V216L826 221H705Z')
    line('M776 177V147M776 160L797 144M789 147L796 142L801 152 M820 196L830 166',4)
    block(769,158,15,9)
    deckEdge(701,191,139);deckEdge(721,213,124);deckEdge(262,219,82)
    row(737,199,11,9,6,8);row(747,228,8,10,5,5)
    rails(696,182,5);rails(650,205,5);rails(205,243,6);rails(370,252,7)
    gallery(560,260,5);gallery(197,265,5);gallery(700,252,8)
    fill('M154 283V268H187V253H324V262H376V270H525V257H610V241H654V252H730V244H845V255H910V270Z',steel)
    raised(179,275,-.84);raised(911,239,.84);raised(1004,260,.85)
    block(884,240,54,26,steel)
    cabin(275,233,-.79);cabin(529,259,-.75);cabin(664,234,.77)
    vents(49,281,3,19);vents(362,262,2);vents(481,267,2);vents(860,249,1)
    fill('M58 285V273H90L102 282ZM383 269V248H395V240H408V252H417V269ZM530 271V260H594V270ZM659 267V258H737V265Z')
    line('M102 281v-11h31v9M161 254v-16M179 255v-8M213 249v-26M436 231l-22-35v28M402 244v-23M675 211l-10-16M969 257v-8h10v7M1068 251v-12h15v10',3)
    line('M19 290L14 262 M1176 243V214 M1139 245V238H1152V245',3.5)
    rails(81,274,8);rails(401,264,6)
    hull('M6 286L9 281Q497 274 826 263Q1093 254 1194 235L1172 316H19Z',
         'M7 282Q497 274 826 263Q1093 254 1194 235',
         'M8 285Q68 303 282 302L929 290Q1102 286 1187 253L1177 316H12Z',
         'M64 292Q683 286 1117 257')
    row(120,289,6,10,5,3);row(844,269,8,10,5,3)
    fill('M1153 250h16l-10 12Z',dark)
  }
  c.restore()
}
