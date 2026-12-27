output "dns_name" { value = aws_lb.this.dns_name }
output "arn" { value = aws_lb.this.arn }
output "zone_id" { value = aws_lb.this.zone_id }
output "security_group_id" { value = aws_security_group.alb.id }
output "target_group_arns" {
  value = { for k, v in aws_lb_target_group.this : k => v.arn }
}
output "arn_suffix" { value = aws_lb.this.arn_suffix }
