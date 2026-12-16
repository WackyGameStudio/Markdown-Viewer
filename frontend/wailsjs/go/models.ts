export namespace main {

	export class FileNode {
	    name: string;
	    path: string;
	    isDir: boolean;
	    kind: string;
	    children?: FileNode[];

	    static createFrom(source: any = {}) {
	        return new FileNode(source);
	    }

	    constructor(source: any = {}) {
	        if ('string' === typeof source) source = JSON.parse(source);
	        this.name = source["name"];
	        this.path = source["path"];
	        this.isDir = source["isDir"];
	        this.kind = source["kind"];
	        this.children = this.convertValues(source["children"], FileNode);
	    }

		convertValues(a: any, classs: any, asMap: boolean = false): any {
		    if (!a) {
		        return a;
		    }
		    if (a.slice && a.map) {
		        return (a as any[]).map(elem => this.convertValues(elem, classs));
		    } else if ("object" === typeof a) {
		        if (asMap) {
		            for (const key of Object.keys(a)) {
		                a[key] = new classs(a[key]);
		            }
		            return a;
		        }
		        return new classs(a);
		    }
		    return a;
		}
	}
	export class ImageData {
	    dataUrl: string;
	    mimeType: string;
	    size: number;

	    static createFrom(source: any = {}) {
	        return new ImageData(source);
	    }

	    constructor(source: any = {}) {
	        if ('string' === typeof source) source = JSON.parse(source);
	        this.dataUrl = source["dataUrl"];
	        this.mimeType = source["mimeType"];
	        this.size = source["size"];
	    }
	}
	export class MarkdownDocument {
	    content: string;
	    encoding: string;
	    stamp: string;

	    static createFrom(source: any = {}) {
	        return new MarkdownDocument(source);
	    }

	    constructor(source: any = {}) {
	        if ('string' === typeof source) source = JSON.parse(source);
	        this.content = source["content"];
	        this.encoding = source["encoding"];
	        this.stamp = source["stamp"];
	    }
	}
	export class PDFData {
	    base64: string;
	    mimeType: string;
	    size: number;

	    static createFrom(source: any = {}) {
	        return new PDFData(source);
	    }

	    constructor(source: any = {}) {
	        if ('string' === typeof source) source = JSON.parse(source);
	        this.base64 = source["base64"];
	        this.mimeType = source["mimeType"];
	        this.size = source["size"];
	    }
	}
	export class SearchMatch {
	    path: string;
	    line: number;
	    preview: string;

	    static createFrom(source: any = {}) {
	        return new SearchMatch(source);
	    }

	    constructor(source: any = {}) {
	        if ('string' === typeof source) source = JSON.parse(source);
	        this.path = source["path"];
	        this.line = source["line"];
	        this.preview = source["preview"];
	    }
	}
	export class SearchResult {
	    matches: SearchMatch[];
	    truncated: boolean;
	    skipped: number;

	    static createFrom(source: any = {}) {
	        return new SearchResult(source);
	    }

	    constructor(source: any = {}) {
	        if ('string' === typeof source) source = JSON.parse(source);
	        this.matches = this.convertValues(source["matches"], SearchMatch);
	        this.truncated = source["truncated"];
	        this.skipped = source["skipped"];
	    }

		convertValues(a: any, classs: any, asMap: boolean = false): any {
		    if (!a) {
		        return a;
		    }
		    if (a.slice && a.map) {
		        return (a as any[]).map(elem => this.convertValues(elem, classs));
		    } else if ("object" === typeof a) {
		        if (asMap) {
		            for (const key of Object.keys(a)) {
		                a[key] = new classs(a[key]);
		            }
		            return a;
		        }
		        return new classs(a);
		    }
		    return a;
		}
	}

}
