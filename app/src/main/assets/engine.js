const directions=[[1,0],[-1,0],[0,1],[0,-1]];

// Estimate the board background locally so arrow paths do not need a specific
// blue/purple theme. Each tile is much wider than a path stroke, so its modal
// colour is normally the background even when an arrow crosses the tile.
function backgroundTiles(data,width,height,top,bottom) {
    const tile=Math.max(14,Math.round(Math.min(width,height)*.035));
    const columns=Math.ceil(width/tile), rows=Math.ceil((bottom-top)/tile);
    const colors=new Uint8Array(columns*rows*3);
    for (let ty=0;ty<rows;ty++) for (let tx=0;tx<columns;tx++) {
        const counts=new Map();
        const xEnd=Math.min(width,(tx+1)*tile), yStart=top+ty*tile;
        const yEnd=Math.min(bottom,yStart+tile);
        for (let y=yStart;y<yEnd;y+=3) for (let x=tx*tile;x<xEnd;x+=3) {
            const i=(y*width+x)*4;
            const key=((data[i]>>4)<<8)|((data[i+1]>>4)<<4)|(data[i+2]>>4);
            counts.set(key,(counts.get(key)||0)+1);
        }
        let mode=0,frequency=-1;
        for (const [key,count] of counts) if (count>frequency) {mode=key;frequency=count;}
        const offset=(ty*columns+tx)*3;
        colors[offset]=((mode>>8)&15)*16+8;
        colors[offset+1]=((mode>>4)&15)*16+8;
        colors[offset+2]=(mode&15)*16+8;
    }
    return {tile,columns,colors};
}

function scanBoard(data,width,height) {
    // Leave out the game's header (level, hearts, divider) and footer buttons,
    // which would otherwise look like pieces blocking the board.
    const top=Math.round(height*.14), bottom=Math.round(height*.855);
    const background=backgroundTiles(data,width,height,top,bottom);
    const mask=new Uint8Array(width*height);
    const labels=new Int32Array(mask.length);
    for (let pixel=top*width;pixel<bottom*width;pixel++) {
        const i=pixel*4;
        const r=data[i],g=data[i+1],b=data[i+2];
        const x=pixel%width, y=Math.floor(pixel/width);
        const tileIndex=(Math.floor((y-top)/background.tile)*background.columns+
            Math.floor(x/background.tile))*3;
        const dr=Math.abs(r-background.colors[tileIndex]);
        const dg=Math.abs(g-background.colors[tileIndex+1]);
        const db=Math.abs(b-background.colors[tileIndex+2]);
        const paleGridLine=r>180 && g>180 && b>200 && b-r<40 && r-g<40;
        // Compare colour distance rather than hue. This covers light, dark,
        // warm, and cool arrow palettes while rejecting compression noise.
        if (!paleGridLine && dr+dg+db>=42 && Math.max(dr,dg,db)>=20) mask[pixel]=1;
    }
    const pieces=[];
    for (let y=top;y<bottom;y++) for (let x=0;x<width;x++) {
        const start=y*width+x;
        if (!mask[start] || labels[start]) continue;
        const id=pieces.length+1, pixels=[start];
        labels[start]=id;
        let minX=x,maxX=x,minY=y,maxY=y;
        for (let q=0;q<pixels.length;q++) {
            const index=pixels[q],px=index%width,py=Math.floor(index/width);
            minX=Math.min(minX,px); maxX=Math.max(maxX,px);
            minY=Math.min(minY,py); maxY=Math.max(maxY,py);
            for (const [dx,dy] of directions) {
                const nx=px+dx,ny=py+dy,j=ny*width+nx;
                if (nx>=0 && nx<width && ny>=top && ny<bottom && mask[j] && !labels[j]) {
                    labels[j]=id; pixels.push(j);
                }
            }
        }
        pieces.push({id,pixels,minX,maxX,minY,maxY});
    }
    const grid = makeCollisionGrid(data,width,height,labels,pieces);
    return {width,height,top,bottom,data,mask,labels,pieces,grid};
}

function makeCollisionGrid(data,width,height,labels,pieces) {
    const marks=[];
    const diameter=Math.max(3,Math.round(width*.017));
    for (const piece of pieces) {
        const w=piece.maxX-piece.minX+1,h=piece.maxY-piece.minY+1;
        if (w<3 || h<3 || w>diameter || h>diameter || Math.abs(w-h)>4) continue;
        const x=Math.round((piece.minX+piece.maxX)/2), y=Math.round((piece.minY+piece.maxY)/2);
        const color=piece.pixels.some(pixel=>{
            const i=pixel*4,r=data[i],g=data[i+1],b=data[i+2];
            return (g>r+39 && g>b+40) || (g>r+23 && b>r+32) || (r>g+30 && b>g+35) || (b>g+28 && b>r+26 && Math.abs(r-g)<18 && r<165);
        });
        if (color) marks.push({id:piece.id,x,y,w,h});
    }
    // Learn the pitch and origin from repeated visible intersections.
    const distances=new Map();
    for (const mark of marks) for (const other of marks) {
        const distance=Math.abs(mark.x-other.x)<=2 ? Math.abs(mark.y-other.y)
            : Math.abs(mark.y-other.y)<=2 ? Math.abs(mark.x-other.x) : 0;
        if (distance>diameter*1.7 && distance<width*.16) {
            distances.set(distance,(distances.get(distance)||0)+1);
        }
    }
    const dots=new Set();
    let pitch=0, votes=0;
    for (const distance of distances.keys()) {
        const count=(distances.get(distance-1)||0)+(distances.get(distance)||0)+(distances.get(distance+1)||0);
        if (count>votes) {pitch=distance;votes=count;}
    }
    if (votes>=8) {
        const onLine=(diff)=>Math.abs(diff-pitch*Math.round(diff/pitch))<=3;
        const aligned=(anchor,mark)=>onLine(anchor.x-mark.x) && onLine(anchor.y-mark.y);
        let match=[];
        for (const anchor of marks) {
            const alignedMarks=marks.filter(mark=>aligned(anchor,mark));
            if (alignedMarks.length>match.length) match=alignedMarks;
        }
        if (match.length>=5) for (const mark of match) dots.add(mark.id);
    }
    const guideMarks=marks.filter(mark=>dots.has(mark.id));
    const omitted=new Set(dots);
    for (const mark of marks) {
        const piece=pieces[mark.id-1];
        // A rounded cyan intersection can be the only guide dot left visible.
        if (Math.abs(mark.w-mark.h)<=2 && piece.pixels.length>=mark.w*mark.h*.55 &&
            piece.pixels.filter(pixel=>{
                const i=pixel*4;
                return data[i+1]>data[i]+65 && data[i+2]>data[i]+65 &&
                    Math.abs(data[i+1]-data[i+2])<70;
            }).length>=piece.pixels.length*.70) omitted.add(mark.id);
    }
    for (const piece of pieces) {
        // Screenshots can carry a hairline along one side of the display.
        const hairline=piece.maxX-piece.minX<3 && (piece.minX===0 || piece.maxX===width-1);
        // Cleared arrows can leave dots behind. Anything this small is a
        // dot, never an arrow, whatever its colour.
        const dot=piece.maxX-piece.minX<diameter && piece.maxY-piece.minY<diameter;
        if (dot || hairline || piece.pixels.length<=2 || (piece.pixels.length<=5 &&
            guideMarks.some(mark=>Math.abs(piece.minX-mark.x)<=diameter*.62 &&
                Math.abs(piece.minY-mark.y)<=diameter*.62))) omitted.add(piece.id);
    }
    const grid=new Int32Array(width*height);
    for (let i=0;i<labels.length;i++) {
        if (labels[i] && !omitted.has(labels[i])) grid[i]=labels[i];
    }
    return grid;
}

function section(board,id,x,y,dx,dy,max) {
    const belongs=(x,y)=>x>=0 && x<board.width && board.labels[y*board.width+x]===id;
    if (!belongs(x,y)) return null;
    let left=0,right=0;
    while (left<max && belongs(x-dy*(left+1),y+dx*(left+1))) left++;
    while (right<max && belongs(x+dy*(right+1),y-dx*(right+1))) right++;
    return {span:left+right+1,offset:Math.abs(left-right)};
}

// The ruler draws a faint, straight line forward from the arrow tip.
function hasRulerLine(board,x,y,dx,dy,span) {
    const {data,width,height}=board;
    const flank=Math.max(3,Math.round(span*.30));
    const step=Math.max(2,Math.round(span*.16));
    const begin=Math.ceil(span*1.05),end=Math.ceil(span*3.6);
    const strength=(x,y)=>{
        const i=(y*width+x)*4;
        return (data[i]+data[i+1]+data[i+2])/3;
    };
    const inside=(x,y)=>x>=0 && x<width && y>=0 && y<height;
    for (const shift of [0,-1,1,-2,2]) {
        let samples=0, matches=0;
        for (let d=begin;d<=end;d+=step) {
            const cx=x+dx*d+dy*shift,cy=y+dy*d-dx*shift;
            const ax=cx+dy*flank,ay=cy-dx*flank,bx=cx-dy*flank,by=cy+dx*flank;
            if (!inside(ax,ay) || !inside(bx,by)) break;
            if (board.grid[cy*width+cx] || board.grid[ay*width+ax] || board.grid[by*width+bx]) continue;
            const center=strength(cx,cy),a=strength(ax,ay),b=strength(bx,by);
            samples++;
            if (center>=Math.max(a,b)+7 && center<=Math.max(a,b)+45 && Math.abs(a-b)<=13) matches++;
        }
        if (samples>=5 && matches>=5 && matches/samples>=.70) return true;
    }
    return false;
}

function arrowHead(board,piece,badge=null) {
    const {id,pixels}=piece;
    const min=Math.max(6,Math.round(board.width*.013)), max=Math.round(board.width*.072);
    let best=null, conflict=null;
    for (const index of pixels) {
        const x=index%board.width,y=Math.floor(index/board.width);
        for (const [dx,dy] of directions) {
            const ahead=badge ? (x-badge[0])*dx+(y-badge[1])*dy : 0;
            const across=badge ? Math.abs((x-badge[0])*dy-(y-badge[1])*dx) : 0;
            if (badge && (ahead<badge[4]*.30 || ahead>badge[4]*1.9 || across>badge[4]*.30)) continue;
            const base=section(board,id,x,y,dx,dy,max);
            if (base.span<min || base.span>max || base.offset>base.span*.13) continue;
            const sample=t=>{
                const d=Math.max(1,Math.round(base.span*Math.abs(t)))*Math.sign(t);
                return section(board,id,x+dx*d,y+dy*d,dx,dy,max)?.span || 0;
            };
            const stem=sample(-.35),middle=sample(.40),tip=sample(.68),end=sample(1.13);
            const stemFits=stem>=base.span*.22 && stem<=base.span*.58 &&
                sample(-.62)>=stem*.72 && sample(-.62)<=stem*1.38;
            const stemCovered=badge && ahead<=badge[4]*.58+base.span*.62;
            if ((!stemFits && !stemCovered) || middle<base.span*.24 ||
                middle>base.span*.95 || tip>middle || end!==0) continue;
            const guide=hasRulerLine(board,x,y,dx,dy,base.span);
            const score=(stemFits ? base.span/stem : 1.7) - base.offset*.08 - Math.abs(middle/base.span-.55) + (guide ? .55 : 0);
            const head={x,y,dx,dy,span:base.span,guide,score};
            if (best && best.dx===dx && best.dy===dy &&
                Math.hypot(best.x-x,best.y-y)<Math.max(best.span,base.span)) {
                if (score>best.score) best=head;
            } else if (!best || score>best.score) {
                conflict=best; best=head;
            } else if (!conflict || score>conflict.score) conflict=head;
        }
    }
    if (conflict && conflict.score>best.score*.87) return null;
    return best;
}

function clippedSides(board,pieces=board.pieces) {
    const {grid,width,top,bottom}=board;
    const edge=Math.max(1,Math.round(width*.003));
    const sides={left:false,right:false,up:false,down:false};
    for (const piece of pieces) {
        if (!piece.pixels.some(i=>grid[i])) continue;
        sides.left ||= piece.minX<edge;
        sides.right ||= piece.maxX>=width-edge;
        sides.up ||= piece.minY<top+edge;
        sides.down ||= piece.maxY>=bottom-edge;
    }
    return sides;
}

function clearExit(board,piece,head,blockers=null,allowPartial=false) {
    const {x,y,dx,dy,span}=head;
    const {width,top,bottom,grid}=board;
    const edges=board.clipped ??= clippedSides(board);
    if (Object.values(edges).some(Boolean)) {
        const exit=dx<0 ? 'left' : dx>0 ? 'right' : dy<0 ? 'up' : 'down';
        if (!allowPartial || edges[exit] || Object.values(clippedSides(board,[piece])).some(Boolean)) return false;
    }

    // Guide-confirmed exits follow the lane center and can pass the edge of an adjacent arrowhead.
    const radius=head.guide ? Math.ceil(span*.33) : Math.ceil(span*.50)+1;
    for (let steps=0;steps<Math.max(width,bottom-top);steps++) {
        const px=x+steps*dx,py=y+steps*dy;
        if (px<0 || px>=width || py<top || py>=bottom) return !blockers?.size;
        for (let shift=-radius;shift<=radius;shift++) {
            const sx=px+shift*dy,sy=py-shift*dx;
            if (sx<0 || sx>=width || sy<top || sy>=bottom) continue;
            const id=grid[sy*width+sx];
            if (!id || id===piece.id || (board.arrowIds && !board.arrowIds.has(id))) continue;
            if (!blockers) return false;
            blockers.add(id);
        }
    }
    return false;
}

function substantialPieces(board) {
    const area=Math.max(34,board.width*board.width*.00016);
    return board.pieces.filter(p=>p.pixels.length>=area && p.pixels.some(i=>board.grid[i]));
}

function arrowCandidates(board,markers=[]) {
    const badgesByPiece=new Map(markers.filter(marker=>marker[3]).map(marker=>[marker[3],marker]));
    const candidates=substantialPieces(board).map(piece=>({
        piece,head:arrowHead(board,piece,badgesByPiece.get(piece.id) ?? null)
    })).filter(candidate=>candidate.head);
    board.arrowIds=new Set(candidates.map(candidate=>candidate.piece.id));
    return candidates;
}

function exitCorridor(board,head) {
    const {x,y,dx,dy,span}=head;
    const radius=Math.ceil(span*.5)+1;
    return {
        left:dx<0 ? 0 : dx>0 ? x : Math.max(0,x-radius),
        right:dx>0 ? board.width-1 : dx<0 ? x : Math.min(board.width-1,x+radius),
        top:dy<0 ? board.top : dy>0 ? y : Math.max(board.top,y-radius),
        bottom:dy>0 ? board.bottom-1 : dy<0 ? y : Math.min(board.bottom-1,y+radius)
    };
}

function corridorsOverlap(a,b) {
    return a.left<=b.right && a.right>=b.left && a.top<=b.bottom && a.bottom>=b.top;
}

let fuseDigitTemplates;

function fuseGlyph(ink,left,top,right,bottom) {
    let first=bottom,last=top-1;
    for (let y=top;y<bottom;y++) for (let x=left;x<right;x++) {
        if (ink(x,y)) {first=Math.min(first,y);last=Math.max(last,y);}
    }
    if (last<first) return null;
    const width=right-left,height=last-first+1;
    const shape=[];
    for (let y=0;y<12;y++) for (let x=0;x<8;x++) {
        shape.push(ink(left+Math.floor((x+.5)*width/8),first+Math.floor((y+.5)*height/12)));
    }
    return {shape,ratio:width/height};
}

function enclosedSpaces(ink,left,top,right,bottom) {
    const seen=new Set();
    const width=right-left+2;
    let holes=0;
    for (let y=top;y<bottom;y++) for (let x=left;x<right;x++) {
        const key=y*width+x-left;
        if (seen.has(key) || ink(x,y)) continue;
        const queue=[[x,y]];
        seen.add(key);
        let touchesEdge=false;
        for (const [px,py] of queue) {
            if (px===left || px===right-1 || py===top || py===bottom-1) touchesEdge=true;
            for (const [dx,dy] of directions) {
                const nx=px+dx,ny=py+dy,index=ny*width+nx-left;
                if (nx<left || nx>=right || ny<top || ny>=bottom || seen.has(index) || ink(nx,ny)) continue;
                seen.add(index);
                queue.push([nx,ny]);
            }
        }
        if (!touchesEdge) holes++;
    }
    return holes;
}

function readFuse(ink,left,top,right,bottom) {
    const columns=[];
    for (let x=left;x<right;x++) {
        let lit=false;
        for (let y=top;y<bottom;y++) if (ink(x,y)) {lit=true;break;}
        columns.push(lit);
    }
    const runs=[];
    for (let x=0;x<columns.length;x++) {
        if (!columns[x]) continue;
        const start=x;
        while (columns[x+1]) x++;
        runs.push([left+start,left+x+1]);
    }
    if (!runs.length || runs.length>3) return null;
    if (!fuseDigitTemplates) {
        const canvas=document.createElement('canvas');
        canvas.width=48;
        canvas.height=48;
        const ctx=canvas.getContext('2d',{willReadFrequently:true});
        fuseDigitTemplates=Array.from({length:10},(_,number)=>[12,15,18,24,32].map(size=>{
            ctx.font='bold '+size+'px Arial, sans-serif';
            ctx.clearRect(0,0,48,48);
            ctx.fillText(String(number),4,36);
            const alpha=ctx.getImageData(0,0,48,48).data;
            const ink=(x,y)=>alpha[4*(y*48+x)+3]>110;
            const bounds=[];
            for (let x=0;x<48;x++) {
                for (let y=0;y<48;y++) if (ink(x,y)) {bounds.push(x);break;}
            }
            return fuseGlyph(ink,bounds[0],0,bounds.at(-1)+1,48);
        }));
    }
    let count=0;
    for (const [start,end] of runs) {
        const glyph=fuseGlyph(ink,start,top,end,bottom);
        if (!glyph || glyph.ratio>1.05) return null;
        if (enclosedSpaces(ink,start,top,end,bottom)===2) {
            count=count*10+8;
            continue;
        }
        const scores=fuseDigitTemplates.map((templates,digit)=>{
            const errors=templates.map(template=>{
                let different=0,total=0;
                glyph.shape.forEach((value,index)=>{
                    if (value || template.shape[index]) total++;
                    if (value!==template.shape[index]) different++;
                });
                return different/total+Math.abs(glyph.ratio-template.ratio)*.35;
            });
            return {digit,error:Math.min(...errors)};
        }).sort((a,b)=>a.error-b.error);
        if (scores[0].error>.39 || scores[1].error-scores[0].error<.025) return null;
        count=count*10+scores[0].digit;
    }
    return count>0 ? count : null;
}

// Number masks sampled from the compact in-game bomb labels.
const smallFuseMasks=[
    [20,"0000000160f1f3f19311131033106310e3b00000"],
    [33,"00007070f8f818187818783818189898f0f80000"],
    [34,"000000000000f878f87818f879f839f819f8f818"],
    [28,"00002020f8f8dccc18dc18f838f8708ce088f870"],
    [17,"000011f033f070601060106010c0108010800000"],
    [19,"000011e071b03338333831f831f030f011c00000"],
    [32,"00007870f8f81998181838381870d8f0f8f80000"],
    [33,"000000000000f8f898981818783818181818f8f8"],
    [27,"000010007cf8ec180c181c30386070606060fc40"],
    [16,"0000006071f0f1c0338033f03330333021200000"],
    [14,"0000107070f031f031f03370337831f810200000"],
    [27,"000078f8fc788c181830186078607060f8400000"],
    [28,"000000000000f9f89998199839f87198e198f9f8"],
    [22,"0000202078f8dc9c1c18181838387070e0c0f8f8"],
    [11,"0000084018e039e0186018601860186008400000"],
    [16,"000010e071e073c033f033b03330333021e00000"],
    [17,"0000000000007bf078601860186018c019801980"],
    [11,"000000001c601ce00c600c600c600c6008600040"],
    [14,"0000106071f071f031f03370327833f820200000"],
    [15,"00000000000071f071e033e033f03130313031e0"],
    [9,"000002000f800fc009c00dc007c0018003800600"],
    [7,"00000f8007800180030006000600060004000000"],
    [8,"0000000000001f801d8019800f801f8019801f80"],
].map(([count,hex])=>[count,[...hex].flatMap(symbol=>
    [8,4,2,1].map(bit=>Boolean(parseInt(symbol,16)&bit)))]);

function readSmallFuse(ink,x,y,width) {
    const shape=[];
    for (let row=0;row<10;row++) for (let col=0;col<16;col++) {
        shape.push(ink(Math.round(x+(col-7.5)*width/18),Math.round(y+(row-4.5)*width/18)));
    }
    let best=Infinity, next=Infinity, count=null;
    const scores=new Map();
    for (const [number,mask] of smallFuseMasks) {
        let mismatch=0,union=0;
        shape.forEach((value,i)=>{
            if (value || mask[i]) union++;
            if (value!==mask[i]) mismatch++;
        });
        const error=union ? mismatch/union : 1;
        scores.set(number,Math.min(error,scores.get(number) ?? 1));
    }
    for (const [number,error] of scores) {
        if (error<best) {next=best;best=error;count=number;}
        else next=Math.min(next,error);
    }
    return best<=.23 && next-best>=.08 ? count : null;
}

function bombMarkers(board) {
    const {data,width,top,bottom}=board;
    const red=new Uint8Array(width*bottom);
    for (let pixel=width*top;pixel<red.length;pixel++) {
        const i=pixel*4,r=data[i],g=data[i+1],b=data[i+2];
        if (r>=155 && r-g>=85 && r-b>=65 && b<120) red[pixel]=1;
    }
    const markers=[];
    for (let pixel=width*top;pixel<red.length;pixel++) {
        if (!red[pixel]) continue;
        red[pixel]=0;
        const pixels=[pixel];
        let left=width,right=0,topY=bottom,bottomY=0;
        for (let j=0;j<pixels.length;j++) {
            const current=pixels[j],x=current%width,y=Math.floor(current/width);
            left=Math.min(left,x);right=Math.max(right,x);
            topY=Math.min(topY,y);bottomY=Math.max(bottomY,y);
            for (const [dx,dy] of directions) {
                if (x+dx<0 || x+dx>=width) continue;
                const next=current+dx+dy*width;
                if (red[next]) {
                    red[next]=0;
                    pixels.push(next);
                }
            }
        }
        const w=right-left+1,h=bottomY-topY+1;
        if (w<width*.018 || w>width*.09 || h<w*.72 || h>w*1.72 ||
            pixels.length<w*h*.28) continue;
        const ink=(x,y)=>{
            const i=4*(y*width+x);
            const lo=Math.min(data[i],data[i+1],data[i+2]);
            return lo>112 && data[i]>=data[i+2]-18 && data[i]-data[i+1]<90;
        };
        const innerLeft=left+1,innerRight=right;
        const bodyTop=Math.max(topY,bottomY-w+1);
        const innerTop=bodyTop+Math.ceil(w*.27),innerBottom=bottomY-Math.floor(w*.14);
        let white=0;
        for (let y=innerTop;y<innerBottom;y++) for (let x=innerLeft;x<innerRight;x++) {
            if (ink(x,y)) white++;
        }
        if (white>=w*h*.018) markers.push([(left+right)/2,(bodyTop+bottomY)/2,
            readSmallFuse(ink,(left+right)/2,(bodyTop+bottomY)/2,w) ??
                readFuse(ink,innerLeft,innerTop,innerRight,innerBottom),
            board.labels[Math.round((bodyTop+bottomY)/2)*width+Math.round((left+right)/2)],w]);
    }
    return markers;
}

// Schedule the required blocker moves and bomb moves as one-move jobs.
function scheduleFuses(deadlines,dependencies) {
    const due=new Map();
    for (const [bomb,deadline] of deadlines) {
        const pending=[bomb];
        while (pending.length) {
            const id=pending.pop();
            if ((due.get(id) ?? Infinity)<=deadline) continue;
            const prerequisites=dependencies.get(id);
            if (!prerequisites) return null;
            due.set(id,deadline);
            pending.push(...prerequisites);
        }
    }
    const order=[], removed=new Set();
    const required=[...due.keys()].sort((a,b)=>due.get(a)-due.get(b));
    while (order.length<required.length) {
        const ready=required.find(id=>!removed.has(id) &&
            dependencies.get(id).every(blocker=>removed.has(blocker)));
        if (ready===undefined || order.length+1>due.get(ready)) return null;
        order.push(ready);
        removed.add(ready);
    }
    return order;
}

function* eligibleMoves(board,moving,rejected,markers=bombMarkers(board),options=null) {
    const linkedBombs=new Set();
    const badgesByPiece=new Map(markers.filter(marker=>marker[3]).map(marker=>[marker[3],marker]));
    const candidates=options?.candidates ?? arrowCandidates(board,markers);
    // A safe exit near the edge may be too short to show a detectable ruler line.
    for (const [x,y,count,owner] of markers) {
        let closest=null,distance=Infinity;
        for (const candidate of candidates) {
            const {head}=candidate;
            if (owner===candidate.piece.id) {
                closest=candidate;
                break;
            }
            const separation=Math.hypot(head.x-x,head.y-y);
            if (separation<=head.span*1.8 && separation<distance) {
                closest=candidate;
                distance=separation;
            }
        }
        if (closest) {
            linkedBombs.add(closest.piece.id);
            closest.fuse=Math.min(closest.fuse ?? Infinity,count ?? Infinity);
        }
    }
    let planned;
    if (options?.plan && markers.length) {
        if (markers.some(marker=>marker[2]===null) || linkedBombs.size!==markers.length) {
            options.reason='Some bomb counters or arrowheads are unclear. Show the whole board with the ruler on.';
            return;
        }
        const dependencies=new Map();
        for (const {piece,head} of candidates) {
            const blockers=new Set();
            const clear=clearExit(board,piece,head,blockers);
            if (clear || blockers.size) dependencies.set(piece.id,[...blockers]);
        }
        planned=scheduleFuses(candidates.filter(c=>c.fuse!==undefined).map(c=>[c.piece.id,c.fuse]),dependencies);
        if (!planned) {
            options.reason='No verified bomb plan fits the remaining moves.';
            return;
        }
    }
    const byId=new Map(candidates.map(candidate=>[candidate.piece.id,candidate]));
    const urgent=new Map();
    const bombs=candidates.filter(candidate=>candidate.fuse!==undefined)
        .sort((a,b)=>a.fuse-b.fuse);
    for (const bomb of bombs) {
        const pending=[bomb];
        while (pending.length) {
            const {piece,head}=pending.pop();
            if (urgent.has(piece.id)) continue;
            urgent.set(piece.id,bomb.fuse);
            const blockers=new Set();
            clearExit(board,piece,head,blockers);
            for (const id of blockers) {
                const candidate=byId.get(id);
                if (candidate && !urgent.has(id)) pending.push(candidate);
            }
        }
    }
    candidates.sort((a,b)=>(urgent.get(a.piece.id) ?? Infinity)-(urgent.get(b.piece.id) ?? Infinity) ||
        Number(b.fuse!==undefined)-Number(a.fuse!==undefined) ||
        Number(b.head.guide)-Number(a.head.guide));
    for (const {piece,head} of candidates) {
        if (planned && piece.id!==planned[0]) continue;
        if (bombs.length && !urgent.has(piece.id)) continue;
        if (!clearExit(board,piece,head,null,options?.partial && !markers.length)) continue;
        const corridor=exitCorridor(board,head);
        if (rejected.some(move=>sameArrowHead(head,move.head)) ||
            moving.some(move=>sameTappedArrow(head,move))) continue;
        const pick=Math.max(2,Math.round(head.span*.34));
        const point=[(head.x-head.dx*pick)/board.width,(head.y-head.dy*pick)/board.height];
        const headPixels=piece.pixels.filter(i=>
            Math.abs(i%board.width-head.x)<=head.span &&
            Math.abs(Math.floor(i/board.width)-head.y)<=head.span);
        yield {point,piece:piece.pixels,corridor,bounds:pieceBounds(piece),head,headPixels,
            clearFrames:0,heldFrames:0,departed:false};

    }
}

function chooseMove(board,moving=[],rejected=[]) {
    return eligibleMoves(board,moving,rejected).next().value ?? null;
}

function independentExit(a,b) {
    return !corridorsOverlap(a.corridor,b.corridor) &&
        !corridorsOverlap(a.corridor,b.bounds) &&
        !corridorsOverlap(b.corridor,a.bounds);
}

function pieceBounds(piece) {
    return {left:piece.minX,right:piece.maxX,top:piece.minY,bottom:piece.maxY};
}

function sameArrowHead(head,old) {
    return head.dx===old.dx && head.dy===old.dy &&
        Math.hypot(head.x-old.x,head.y-old.y)<=Math.max(3,old.span*.30);
}

function arrowHeadStillPresent(board,move) {
    const {x,y}=move.head;
    const id=board.grid[y*board.width+x];
    return id!==0 && move.headPixels.filter(i=>board.grid[i]===id).length>=move.headPixels.length*.80;
}

function sameTappedArrow(head,move) {
    if (sameArrowHead(head,move.head)) return true;
    if (!move.departed) return false;
    const old=move.head;
    if (old.dx!==head.dx || old.dy!==head.dy) return false;
    const dx=head.x-old.x,dy=head.y-old.y;
    return dx*old.dx+dy*old.dy>=-2 &&
        Math.abs(dx*old.dy-dy*old.dx)<=Math.max(2,old.span*.20);
}

function flightIsClear(board,move) {
    if (move.piece.some(i=>board.grid[i])) return false;
    const {left,right,top,bottom}=move.corridor;
    for(let y=top;y<=bottom;y++) for(let x=left;x<=right;x++) {
        if (board.grid[y*board.width+x]) return false;
    }
    return true;
}

// Completion title sampled from the supplied default-theme recording.
const completionTitle = [
    "0000000000000000000000000000000000000000000000000000000000000000000000000000000000000000",
    "0001100000000000000000000000110000011000000000000000000000000000100000000000000000011000",
    "0001100000000000000000000000110001111100000000000000000000000001100000000110000000011000",
    "0001100000000000000000000000110001110111000000000000000000000001100000000110000000011000",
    "0001100000011110100110111100110011100011000010011111011011001101100111101111010010011000",
    "0001100000110110110110110110110011000000000011011011111111001101101101101111000011011000",
    "0001100000111110110110111110110011000000010001011011001111001101101111100110001011001000",
    "0001100000111110110101111110110001100011110001111011001111001101101111100110110011001000",
    "0000111110110110011100110110110001111110011011011011001111101101101101100110011010001000",
    "0001111110011100011100011100110000111100001100011011001111111101100001000111011110011000",
    "0000000000000000000000000000000000000000000000000000000011000000000000000000000000000000",
    "0000000000000000000000000000000000000000000000000000000011000000000000000000000000000000",
];

// Recognize the wide, centered next-level button in both supported game themes.
function nextLevelButton(data,width,height) {
    const buttonColor=(x,y)=>{
        const i=(y*width+x)*4;
        const r=data[i],g=data[i+1],b=data[i+2];
        const blue=b>=200 && b-r>=110 && g-r>=30 && r<=120;
        const purple=r>=75 && r<=180 && g<100 && b>=120 &&
            b-r>=0 && r-g>50 && b-g>70;
        return blue || purple;
    };
    const middle=Math.floor(width/2);
    let first=-1,last=-1,rows=0,best=null;
    const save=()=>{
        if (first>=0 && last-first>=height*.025 && last-first<=height*.12 &&
            rows>=height*.01 && (!best || rows>best.rows)) {
            best={first,last,rows};
        }
        first=-1; last=-1; rows=0;
    };
    for (let y=Math.round(height*.66);y<height*.90;y++) {
        let left=width,right=-1,count=0;
        for (let x=Math.round(width*.12);x<width*.88;x++) {
            if (!buttonColor(x,y)) continue;
            left=Math.min(left,x);
            right=Math.max(right,x);
            count++;
        }
        const span=right-left;
        const matches=span>width*.30 && span<width*.75 &&
            Math.abs((left+right)/2-middle)<width*.06 && count>width*.08;
        if (matches) {
            if (first<0) first=y;
            last=y;
            rows++;
        } else if (last>=0 && y-last>2) save();
    }
    save();
    return best ? [.5,(best.first+best.last)/2/height] : null;
}

function completionButton(data,width,height) {
    const rgb=(x,y)=>{
        const i=(Math.round(y*height)*width+Math.round(x*width))*4;
        return [data[i],data[i+1],data[i+2]];
    };
    const green=([r,g,b])=>g>93 && g>r+42 && g>b+28;
    const blue=([r,g,b])=>b>115 && b>r+54 && g>r+45;
    if (![.53,.88].every(x=>green(rgb(x,.392))) ||
        ![.12,.46].every(x=>blue(rgb(x,.392)))) return nextLevelButton(data,width,height);
    let hit=0,total=0;
    for (let row=0;row<12;row++) for(let col=0;col<88;col++) {
        const [r,g,b]=rgb((119+col*4)/584,(116+row*3.5)/1280);
        const white=Math.min(r,g,b)>125 && Math.max(r,g,b)-Math.min(r,g,b)<65;
        const expected=completionTitle[row][col]==="1";
        if (white || expected) total++;
        if (white && expected) hit++;
    }
    return hit/total>=.62 ? [.707,.400] : nextLevelButton(data,width,height);
}

const rulerIcon=[
    "000000000001110","000000000011111","000000000111011",
    "000000000111111","000000011111110","000000111111100",
    "000001111111000","000011111110000","000011111100000",
    "001111111000000","011111110000000","111111100000000",
    "111111000000000","011110000000000","001100000000000"
];

function rulerControl(data,width,height) {
    const scale=width/584;
    const rgb=(x,y)=>4*(Math.round(y)*width+Math.round(x));
    const white=i=>Math.min(data[i],data[i+1],data[i+2])>=164 &&
        Math.max(data[i],data[i+1],data[i+2])-Math.min(data[i],data[i+1],data[i+2])<=80;
    const blue=i=>data[i+2]>=175 && data[i+2]-data[i]>=65 && data[i+2]-data[i+1]>=50;
    let best=null;
    const step=Math.max(1,Math.round(2*scale));
    for (let y=Math.round(height*.77);y<height*.94;y+=step) {
        for (let x=Math.round(width*.765);x<width*.83;x+=step) {
            if (![-1,1].every(dx=>[-1,1].every(dy=>blue(rgb(x+dx*25*scale,y+dy*22*scale))))) continue;
            let hit=0,total=0;
            for (let row=0;row<15;row++) for (let col=0;col<15;col++) {
                const expected=rulerIcon[row][col]==="1";
                const actual=white(rgb(x+(col-7)*3*scale,y+(row-7)*3*scale));
                if (expected || actual) total++;
                if (expected && actual) hit++;
            }
            const score=hit/total;
            if (score>=.70 && (!best || score>best.score)) best={x,y,score};
        }
    }
    if (!best) return null;
    const {x,y}=best;
    const sides=directions.filter(([dx,dy])=>{
        for (let offset=33;offset<=43;offset++) {
            let lit=0;
            for (let shift=-18;shift<=18;shift+=6) {
                if (white(rgb(x+(dx*offset+dy*shift)*scale,y+(dy*offset-dx*shift)*scale))) lit++;
            }
            if (lit>=5) return true;
        }
        return false;
    });
    return {point:[x/width,y/height],active:sides.length>=2};
}

function gridControl(data,width,height) {
    const left=Math.round(width*.79),right=Math.round(width*.96);
    const top=Math.round(height*.86),bottom=Math.round(height*.95);
    const dark=(x,y)=>{
        const i=(y*width+x)*4;
        return data[i]<90 && data[i+1]<95 && data[i+2]<145 && data[i+2]>data[i]+15;
    };
    const rows=[],columns=[];
    let ink=0;
    for (let y=top;y<bottom;y++) {
        let count=0;
        for (let x=left;x<right;x++) if (dark(x,y)) count++;
        if (count) {rows.push([y,count]);ink+=count;}
    }
    for (let x=left;x<right;x++) {
        let count=0;
        for (let y=top;y<bottom;y++) if (dark(x,y)) count++;
        if (count) columns.push([x,count]);
    }
    const rowHits=rows.filter(([,count])=>count>(right-left)*.20);
    const columnHits=columns.filter(([,count])=>count>(bottom-top)*.20);
    const separated=(hits,minimum)=>hits.some(([position],index)=>
        hits.slice(index+1).some(([other])=>other-position>=minimum));
    if (ink<(right-left)*(bottom-top)*.01 ||
        !separated(rowHits,height*.006) || !separated(columnHits,width*.015)) return null;
    const x=(columnHits[0][0]+columnHits.at(-1)[0])/2;
    const y=(rowHits[0][0]+rowHits.at(-1)[0])/2;
    const lavender=(x,y)=>{
        const i=(y*width+x)*4;
        return data[i]>185 && data[i+1]>180 && data[i+2]>205 &&
            data[i+2]-data[i]>6 && data[i+2]-data[i+1]>6;
    };
    const lineColumns=[];
    for (let x=Math.round(width*.05);x<width*.95;x++) {
        let count=0;
        for (let y=Math.round(height*.14);y<height*.90;y+=3) if (lavender(x,y)) count++;
        if (count>height*.10) lineColumns.push(x);
    }
    const distinctLines=(positions,spacing)=>{
        let lines=0,last=-Infinity;
        for (const position of positions) if (position-last>=spacing) {
            lines++;
            last=position;
        }
        return lines;
    };
    const active=distinctLines(lineColumns,width*.02)>=3;
    return {point:[x/width,y/height],active};
}

function isGameplay(data,width,height) {
    let gold=0;
    for (let y=Math.floor(height*.05);y<height*.106;y+=2) {
        for(let x=Math.floor(width*.29);x<width*.72;x+=2) {
            const i=(y*width+x)*4;
            if (data[i]>177 && data[i+1]>140 && data[i+2]<105) gold++;
        }
    }
    return gold>width*height*.00008;
}
