import { Component, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { forkJoin, of } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { ApiService } from '../../core/api.service';
import { AuthService } from '../../core/auth.service';
import { Analytics, CloudDocument, ProcessingStatus } from '../../core/models';

@Component({selector:'cd-dashboard',standalone:true,imports:[DatePipe,DecimalPipe,RouterLink],template:`
<div class="page-heading"><div><span class="eyebrow">YOUR WORKSPACE</span><h1>Good {{ greeting }}, {{ firstName }}<span class="heading-period">.</span></h1><p>Here’s what’s happening across your documents.</p></div><a class="btn btn-primary" routerLink="/documents"><span class="btn-plus">＋</span> Add documents</a></div>
@if(error()){<div class="alert alert-warning">{{error()}}</div>}
<div class="metric-grid">
 <article class="metric-card"><div class="metric-top"><span>Total documents</span><span class="metric-icon icon-blue">▤</span></div><div class="metric-value">{{analytics()?.totalUploadedDocuments ?? documents().length | number}}</div><div class="metric-note">Uploaded to your workspace</div><div class="metric-accent accent-blue"></div></article>
 <article class="metric-card"><div class="metric-top"><span>Successfully processed</span><span class="metric-icon icon-green">✓</span></div><div class="metric-value">{{analytics()?.successfullyProcessedDocuments ?? completed}}</div><div class="metric-note">Validated and ready to use</div><div class="metric-accent accent-green"></div></article>
 <article class="metric-card"><div class="metric-top"><span>Needs your review</span><span class="metric-icon icon-amber">◷</span></div><div class="metric-value">{{analytics()?.documentsRequiringReview ?? reviewCount}}</div><div class="metric-note">Waiting for a human decision</div><div class="metric-accent accent-amber"></div></article>
 <article class="metric-card"><div class="metric-top"><span>Processing issues</span><span class="metric-icon icon-rose">!</span></div><div class="metric-value">{{analytics()?.failedProcessingJobs ?? failed}}</div><div class="metric-note">Jobs that need attention</div><div class="metric-accent accent-rose"></div></article>
</div>
<div class="dashboard-grid"><section class="panel recent-panel"><div class="panel-heading"><div><h3>Recent documents</h3><p>Your latest uploads and their progress</p></div><a class="text-link" routerLink="/documents">View all documents <span>→</span></a></div>
@if(loading()){<div class="loading-state"><span class="spinner"></span> Loading your workspace…</div>} @else if(documents().length===0){<div class="empty-state"><span class="empty-icon">▤</span><strong>No documents yet</strong><p>Upload your first invoice or receipt to see it appear here.</p><a routerLink="/documents" class="text-link">Upload a document →</a></div>} @else {
<div class="table-wrap"><table class="data-table"><thead><tr><th>DOCUMENT</th><th>TYPE</th><th>UPLOADED</th><th>STATUS</th><th></th></tr></thead><tbody>@for(doc of documents().slice(0,6);track doc.id){<tr><td><div class="file-cell"><span class="file-icon">{{doc.mimeType==='application/pdf'?'PDF':'IMG'}}</span><span><strong>{{doc.originalFilename}}</strong><small>{{formatSize(doc.fileSize)}}</small></span></div></td><td><span class="type-label">{{doc.documentType}}</span></td><td>{{doc.createdAt | date:'MMM d, y'}}</td><td><span class="status-pill" [class.status-green]="doc.status==='UPLOADED'" [class.status-neutral]="doc.status==='REGISTERED'"><i></i>{{doc.status==='UPLOADED'?'Uploaded':'Awaiting upload'}}</span></td><td><a class="row-arrow" routerLink="/documents">↗</a></td></tr>}</tbody></table></div>}
</section><section class="panel insight-panel"><div class="panel-heading"><div><h3>At a glance</h3><p>Processing activity</p></div><span class="panel-icon">✳</span></div><div class="activity-summary"><div class="activity-number">{{documents().length}}</div><div><strong>Documents in workspace</strong><small>Across invoices and receipts</small></div></div><div class="progress-list"><div class="progress-row"><div><span>Uploaded</span><strong>{{uploadedPercent}}%</strong></div><div class="progress-track"><i class="progress-teal" [style.width.%]="uploadedPercent"></i></div></div><div class="progress-row"><div><span>Awaiting upload</span><strong>{{registeredPercent}}%</strong></div><div class="progress-track"><i class="progress-muted" [style.width.%]="registeredPercent"></i></div></div></div><div class="insight-foot"><span class="insight-check">✓</span><p><strong>Your data, your decisions.</strong><br>AI enrichment is a suggestion layer. Review extracted details before relying on them.</p></div></section></div>
<section class="quick-actions"><div><span class="eyebrow">KEEP THINGS MOVING</span><h3>Make your next move</h3></div><a routerLink="/documents" class="quick-action"><span class="quick-icon">＋</span><span><strong>Upload documents</strong><small>Add invoices or receipts</small></span><b>→</b></a><a routerLink="/review" class="quick-action"><span class="quick-icon quick-icon-amber">◎</span><span><strong>Review extracted data</strong><small>Check items that need attention</small></span><b>→</b></a><a routerLink="/analytics" class="quick-action"><span class="quick-icon quick-icon-blue">⌁</span><span><strong>Explore analytics</strong><small>Understand your expense activity</small></span><b>→</b></a></section>
`})
export class DashboardComponent {
 private api=inject(ApiService);private auth=inject(AuthService);
 documents=signal<CloudDocument[]>([]);analytics=signal<Analytics|null>(null);loading=signal(true);error=signal('');
 get companyId(){return this.auth.activeMembership()?.companyId??'';}
 get firstName(){return (this.auth.profile()?.email.split('@')[0]??'there').split(/[._-]/)[0];}
 get greeting(){const h=new Date().getHours();return h<12?'morning':h<18?'afternoon':'evening';}
 get completed(){return 0;}get reviewCount(){return 0;}get failed(){return 0;}
 get uploadedPercent(){const n=this.documents().length;return n?Math.round(this.documents().filter(x=>x.status==='UPLOADED').length/n*100):0;}
 get registeredPercent(){return 100-this.uploadedPercent;}
 constructor(){if(this.companyId){this.api.listDocuments(this.companyId).subscribe({next:d=>{this.documents.set(d);this.loading.set(false);},error:()=>{this.error.set('We could not load your documents. Please refresh to try again.');this.loading.set(false);}});const end=new Date(),start=new Date();start.setMonth(start.getMonth()-11);this.api.getAnalytics(this.companyId,start.toISOString().slice(0,10),end.toISOString().slice(0,10)).subscribe({next:a=>this.analytics.set(a),error:()=>{}});}else{this.loading.set(false);this.error.set('No company workspace is associated with this account.');}}
 formatSize(bytes:number){return bytes<1024*1024?(bytes/1024).toFixed(0)+' KB':(bytes/1024/1024).toFixed(1)+' MB';}
}